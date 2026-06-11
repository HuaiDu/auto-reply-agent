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
import com.autoreplay.memory.ContextTrimmer;
import com.autoreplay.memory.MemoryService;
import com.autoreplay.memory.PgMemoryStore;
import com.autoreplay.memory.TrimResult;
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
 *   <li><b>消息路由</b> — 白名单校验 + 令牌桶限流</li>
 *   <li><b>内容安全</b> — 敏感词过滤，拦截内容不写入记忆</li>
 *   <li><b>记忆写入</b> — 用户消息存入 Redis + PostgreSQL</li>
 *   <li><b>上下文加载 + 摘要压缩</b> — 从 Redis 读取历史 + 已有摘要，
 *       通过 {@link ContextTrimmer#trimWithSummary} 执行滑动窗口裁剪，
 *       超出窗口的旧消息由 LLM 压缩为摘要，窗口内消息保持完整</li>
 *   <li><b>意图识别</b> — LLM Function Calling（含摘要 + 工具列表）</li>
 *   <li><b>工具调度</b> — ToolDispatcher 执行（超时+重试）</li>
 *   <li><b>回复生成</b> — 工具结果注入 Prompt，拟人化中文回复</li>
 *   <li><b>摘要持久化</b> — 新生成的摘要写回 Redis</li>
 *   <li><b>记忆持久化</b> — Agent 回复写回 Redis + PostgreSQL</li>
 *   <li><b>平台推送</b> — 按 platform 选择钉钉/微信适配器</li>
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
    private final ContextTrimmer contextTrimmer;
    private final List<MessageAdapter> messageAdapters;
    private final MessageRouter messageRouter;

    public CoreEventHandler(IntentEngine intentEngine,
                            ReplyGenerator replyGenerator,
                            ToolDispatcher toolDispatcher,
                            MemoryService memoryService,
                            PgMemoryStore pgMemoryStore,
                            ContentFilter contentFilter,
                            ContextTrimmer contextTrimmer,
                            List<MessageAdapter> messageAdapters,
                            MessageRouter messageRouter) {
        this.intentEngine = intentEngine;
        this.replyGenerator = replyGenerator;
        this.toolDispatcher = toolDispatcher;
        this.memoryService = memoryService;
        this.pgMemoryStore = pgMemoryStore;
        this.contentFilter = contentFilter;
        this.contextTrimmer = contextTrimmer;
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
     * <p>严格按 10 步顺序执行。任一步骤拦截则提前 return。
     * 新增「摘要压缩」步骤：长对话自动调用 LLM 将旧消息压缩为摘要，
     * 避免 Token 溢出同时保留关键上下文，防止 Agent「痴呆」。
     *
     * @param event 包含标准化 {@link MessageDTO} 的消息事件
     */
    @Async
    @EventListener
    public void handleMessage(MessageReceivedEvent event) {
        MessageDTO msg = event.getMessage();
        try {
            log.info("Processing message: session={}, sender={}",
                    msg.getConversationId(), msg.getSenderId());

            // 1. 消息路由：白名单 + 限流
        if (!messageRouter.shouldProcess(msg)) {
            log.info("Message rejected by router: sender={}", msg.getSenderId());
            return;
        }

        // 2. 内容安全检查：敏感内容不进入短期或长期记忆
        ContentFilter.Result filterResult = contentFilter.check(msg.getContent());
        if (!filterResult.isSafe()) {
            log.warn("Message filtered: {}", filterResult.getReason());
            return;
        }

        // 3. 保存用户消息到记忆
        Message userMsg = Message.builder()
                .sessionId(msg.getConversationId())
                .role("user")
                .content(msg.getContent())
                .createdAt(Instant.now())
                .build();
        memoryService.append(msg.getConversationId(), userMsg);
        pgMemoryStore.save(userMsg);

        // 4. 加载上下文 + 滑动窗口摘要压缩
        List<Message> context = memoryService.getContext(msg.getConversationId());
        String existingSummary = memoryService.getSummary(msg.getConversationId());
        TrimResult trimmed = contextTrimmer.trimWithSummary(context, existingSummary);

        // 构建 LLM 用的历史列表：摘要作为 system 消息前置
        List<Map<String, String>> history = new ArrayList<>();
        if (trimmed.hasSummary()) {
            Map<String, String> summaryEntry = new HashMap<>();
            summaryEntry.put("role", "system");
            summaryEntry.put("content", "[历史对话摘要]\n" + trimmed.getSummary());
            history.add(summaryEntry);
        }
        history.addAll(convertToHistory(trimmed.getRecentMessages()));

        // 5. 意图识别（传入可用工具列表 + 含摘要的上下文）
        List<Map<String, Object>> availableTools = toolDispatcher.getAvailableTools();
        IntentResult intent = intentEngine.classify(
                msg.getContent(), history, availableTools);

        // 6. 工具调用（如果需要）
        String toolResult = "";
        List<String> invokedTools = new ArrayList<>();
        if (intent.isNeedTool() && intent.getSuggestedTool() != null) {
            invokedTools.add(intent.getSuggestedTool());
            ToolResult tr = toolDispatcher.dispatch(
                    intent.getSuggestedTool(),
                    intent.getToolParams() != null
                            ? intent.getToolParams() : Map.of());
            toolResult = tr.isSuccess() ? tr.getData()
                    : "工具执行失败: " + tr.getErrorMessage();
        }

        // 7. 生成回复（含摘要的上下文）
        String replyContent = replyGenerator.generate(
                msg.getContent(), toolResult, history);

        // 8. 持久化新的摘要（如果有更新）
        if (trimmed.isSummaryUpdated() && trimmed.hasSummary()) {
            memoryService.saveSummary(msg.getConversationId(), trimmed.getSummary());
        }

        // 9. 保存 Agent 回复到记忆
        Message agentMsg = Message.builder()
                .sessionId(msg.getConversationId())
                .role("agent")
                .content(replyContent)
                .intentType(intent.getIntentType())
                .createdAt(Instant.now())
                .build();
        memoryService.append(msg.getConversationId(), agentMsg);
        pgMemoryStore.save(agentMsg);

        // 10. 推送回复（按平台选择适配器）
        ReplyDTO reply = ReplyDTO.builder()
                .conversationId(msg.getConversationId())
                .receiverId(msg.getSenderId())
                .content(replyContent)
                .build();
        getAdapter(msg.getPlatform()).sendReply(reply);

        log.info("Message processed: session={}, intent={}, tool={}, summaryUpdated={}",
                msg.getConversationId(), intent.getIntentType(),
                intent.getSuggestedTool(), trimmed.isSummaryUpdated());
        log.info("Message observability: session={}, platform={}, sender={}, "
                        + "intent={}, invokedTools={}, historyMessages={}, "
                        + "summaryUpdated={}, replyLength={}",
                msg.getConversationId(), msg.getPlatform(), msg.getSenderId(),
                intent.getIntentType(), invokedTools, history.size(),
                trimmed.isSummaryUpdated(),
                replyContent != null ? replyContent.length() : 0);

        } catch (Exception e) {
            log.error("Unhandled exception in message pipeline: "
                    + "session={}, sender={}, content={}",
                    msg.getConversationId(), msg.getSenderId(),
                    msg.getContent() != null
                            ? msg.getContent().substring(0,
                                    Math.min(200, msg.getContent().length()))
                            : "<null>", e);
        }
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
