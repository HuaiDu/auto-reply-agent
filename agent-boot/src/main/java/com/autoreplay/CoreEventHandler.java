package com.autoreplay;

import com.autoreplay.adapter.router.MessageRouter;
import com.autoreplay.adapter.spi.MessageAdapter;
import com.autoreplay.core.dto.MessageDTO;
import com.autoreplay.core.event.MessageReceivedEvent;
import com.autoreplay.core.dto.ReplyDTO;
import com.autoreplay.core.intent.IntentEngine;
import com.autoreplay.core.intent.IntentResult;
import com.autoreplay.core.reply.ReplyGenerator;
import com.autoreplay.core.security.ContentFilter;
import com.autoreplay.memory.MemoryService;
import com.autoreplay.memory.PgMemoryStore;
import com.autoreplay.memory.entity.Message;
import com.autoreplay.tool.dispatcher.ToolDispatcher;
import com.autoreplay.tool.spi.ToolResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 核心事件处理器 —— 整个 AI Agent 的中央编排器。
 *
 * <p>消费 Controller 层发布的 {@link MessageReceivedEvent}，按序执行完整的消息处理管线：
 * <ol>
 *   <li><b>消息路由</b> — 白名单校验 + 令牌桶限流，拦截非法/超频请求</li>
 *   <li><b>记忆写入</b> — 将用户消息同时存入 Redis（短期）和 PostgreSQL（长期）</li>
 *   <li><b>内容安全</b> — 敏感词过滤，命中则丢弃不回复</li>
 *   <li><b>上下文加载</b> — 从 Redis 读取最近 N 轮对话作为 LLM 上下文</li>
 *   <li><b>意图识别</b> — 调用 LLM，传入 ToolRegistry 中所有可用工具定义做 Function Calling</li>
 *   <li><b>工具调度</b> — 若 LLM 判定需要调用工具，通过 ToolDispatcher 执行（含超时+重试）</li>
 *   <li><b>回复生成</b> — 将工具执行结果注入 Prompt，生成拟人化中文回复</li>
 *   <li><b>记忆持久化</b> — Agent 回复写回 Redis + PostgreSQL，形成完整对话链</li>
 *   <li><b>平台推送</b> — 根据消息 platform 字段自动选择钉钉/微信适配器推送回复</li>
 * </ol>
 *
 * <p>通过 {@code @Async} 异步执行，避免阻塞 Webhook 的 HTTP 响应。
 * 钉钉/微信均要求在 5s 内同步返回 200，实际 LLM 处理在后台完成。
 */
@Component
public class CoreEventHandler {

    private static final Logger log = LoggerFactory.getLogger(CoreEventHandler.class);

    private final IntentEngine intentEngine;
    private final ReplyGenerator replyGenerator;
    private final ToolDispatcher toolDispatcher;
    private final MemoryService memoryService;
    private final PgMemoryStore pgMemoryStore;
    private final ContentFilter contentFilter;
    private final List<MessageAdapter> messageAdapters;
    private final MessageRouter messageRouter;

    public CoreEventHandler(IntentEngine intentEngine,
                            ReplyGenerator replyGenerator,
                            ToolDispatcher toolDispatcher,
                            MemoryService memoryService,
                            PgMemoryStore pgMemoryStore,
                            ContentFilter contentFilter,
                            List<MessageAdapter> messageAdapters,
                            MessageRouter messageRouter) {
        this.intentEngine = intentEngine;
        this.replyGenerator = replyGenerator;
        this.toolDispatcher = toolDispatcher;
        this.memoryService = memoryService;
        this.pgMemoryStore = pgMemoryStore;
        this.contentFilter = contentFilter;
        this.messageAdapters = messageAdapters;
        this.messageRouter = messageRouter;
    }

    /**
     * 按消息来源平台匹配对应的 {@link MessageAdapter}。
     *
     * <p>Spring 容器中可能存在多个 MessageAdapter 实现（如钉钉、微信），
     * 通过 {@link MessageAdapter#platform()} 返回值进行精确匹配。
     *
     * @param platform 平台标识（"dingtalk" 或 "wecom"），来自 MessageDTO.platform
     * @return 匹配的适配器实例
     * @throws IllegalStateException 未找到对应平台的适配器时抛出
     */
    private MessageAdapter getAdapter(String platform) {
        return messageAdapters.stream()
                .filter(a -> a.platform().equals(platform))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException(
                        "No MessageAdapter found for platform: " + platform));
    }

    /**
     * 消息处理主入口 —— 异步消费 {@link MessageReceivedEvent}。
     *
     * <p>这是整个 Agent 的核心管线，严格按 9 步顺序执行。
     * 任一步骤拦截（路由拒绝 / 敏感词命中）则提前 return，不消耗 LLM Token。
     *
     * <p>{@code @Async} 确保 HTTP 响应快速返回 200，
     * LLM 调用（可能耗时 5-10s）在独立线程池中完成。
     *
     * @param event 包含标准化 {@link MessageDTO} 的消息事件
     */
    @Async
    @EventListener
    public void handleMessage(MessageReceivedEvent event) {
        MessageDTO msg = event.getMessage();
        log.info("Processing message: session={}, sender={}",
                msg.getConversationId(), msg.getSenderId());

        // 1. 消息路由：白名单 + 限流
        if (!messageRouter.shouldProcess(msg)) {
            log.info("Message rejected by router: sender={}", msg.getSenderId());
            return;
        }

        // 2. 保存用户消息到记忆
        Message userMsg = Message.builder()
                .sessionId(msg.getConversationId())
                .role("user")
                .content(msg.getContent())
                .createdAt(Instant.now())
                .build();
        memoryService.append(msg.getConversationId(), userMsg);
        pgMemoryStore.save(userMsg);

        // 3. 内容安全检查
        ContentFilter.Result filterResult = contentFilter.check(msg.getContent());
        if (!filterResult.isSafe()) {
            log.warn("Message filtered: {}", filterResult.getReason());
            return;
        }

        // 4. 加载上下文
        List<Message> context = memoryService.getContext(msg.getConversationId());
        List<Map<String, String>> history = convertToHistory(context);

        // 5. 意图识别（传入可用工具列表供 LLM 做 Function Calling）
        List<Map<String, Object>> availableTools = toolDispatcher.getAvailableTools();
        IntentResult intent = intentEngine.classify(
                msg.getContent(), history, availableTools);

        // 6. 工具调用（如果需要）
        String toolResult = "";
        if (intent.isNeedTool() && intent.getSuggestedTool() != null) {
            ToolResult tr = toolDispatcher.dispatch(
                    intent.getSuggestedTool(),
                    intent.getToolParams() != null
                            ? intent.getToolParams() : Map.of());
            toolResult = tr.isSuccess() ? tr.getData()
                    : "工具执行失败: " + tr.getErrorMessage();
        }

        // 7. 生成回复
        String replyContent = replyGenerator.generate(
                msg.getContent(), toolResult, history);

        // 8. 保存 Agent 回复到记忆
        Message agentMsg = Message.builder()
                .sessionId(msg.getConversationId())
                .role("agent")
                .content(replyContent)
                .intentType(intent.getIntentType())
                .createdAt(Instant.now())
                .build();
        memoryService.append(msg.getConversationId(), agentMsg);
        pgMemoryStore.save(agentMsg);

        // 9. 推送回复（按平台选择适配器）
        ReplyDTO reply = ReplyDTO.builder()
                .conversationId(msg.getConversationId())
                .receiverId(msg.getSenderId())
                .content(replyContent)
                .build();
        getAdapter(msg.getPlatform()).sendReply(reply);

        log.info("Message processed: session={}, intent={}, tool={}",
                msg.getConversationId(), intent.getIntentType(),
                intent.getSuggestedTool());
    }

    private List<Map<String, String>> convertToHistory(List<Message> context) {
        List<Map<String, String>> history = new ArrayList<>();
        for (Message m : context) {
            Map<String, String> entry = new HashMap<>();
            entry.put("role", m.getRole());
            entry.put("content", m.getContent());
            history.add(entry);
        }
        return history;
    }
}
