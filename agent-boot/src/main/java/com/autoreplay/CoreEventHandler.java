package com.autoreplay;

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
import com.autoreplay.memory.entity.Session;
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
 * 核心事件处理器。
 * 消费 MessageReceivedEvent，编排完整处理链路：
 * 消息路由 → 记忆加载 → 意图识别 → 工具调度 → 回复生成 → 推送回复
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
    private final MessageAdapter messageAdapter;

    public CoreEventHandler(IntentEngine intentEngine,
                            ReplyGenerator replyGenerator,
                            ToolDispatcher toolDispatcher,
                            MemoryService memoryService,
                            PgMemoryStore pgMemoryStore,
                            ContentFilter contentFilter,
                            MessageAdapter messageAdapter) {
        this.intentEngine = intentEngine;
        this.replyGenerator = replyGenerator;
        this.toolDispatcher = toolDispatcher;
        this.memoryService = memoryService;
        this.pgMemoryStore = pgMemoryStore;
        this.contentFilter = contentFilter;
        this.messageAdapter = messageAdapter;
    }

    @Async
    @EventListener
    public void handleMessage(MessageReceivedEvent event) {
        MessageDTO msg = event.getMessage();
        log.info("Processing message: session={}, sender={}",
                msg.getConversationId(), msg.getSenderId());

        // 1. 保存用户消息到记忆
        Message userMsg = Message.builder()
                .sessionId(msg.getConversationId())
                .role("user")
                .content(msg.getContent())
                .createdAt(Instant.now())
                .build();
        memoryService.append(msg.getConversationId(), userMsg);
        pgMemoryStore.save(userMsg);

        // 2. 内容安全检查
        ContentFilter.Result filterResult = contentFilter.check(msg.getContent());
        if (!filterResult.isSafe()) {
            log.warn("Message filtered: {}", filterResult.getReason());
            return;
        }

        // 3. 加载上下文
        List<Message> context = memoryService.getContext(msg.getConversationId());
        List<Map<String, String>> history = convertToHistory(context);

        // 4. 意图识别
        IntentResult intent = intentEngine.classify(msg.getContent(), history);

        // 5. 工具调用（如果需要）
        String toolResult = "";
        if (intent.isNeedTool() && intent.getSuggestedTool() != null) {
            ToolResult tr = toolDispatcher.dispatch(
                    intent.getSuggestedTool(),
                    intent.getToolParams() != null
                            ? intent.getToolParams() : Map.of());
            toolResult = tr.isSuccess() ? tr.getData()
                    : "工具执行失败: " + tr.getErrorMessage();
        }

        // 6. 生成回复
        String replyContent = replyGenerator.generate(
                msg.getContent(), toolResult, history);

        // 7. 保存 Agent 回复到记忆
        Message agentMsg = Message.builder()
                .sessionId(msg.getConversationId())
                .role("agent")
                .content(replyContent)
                .intentType(intent.getIntentType())
                .createdAt(Instant.now())
                .build();
        memoryService.append(msg.getConversationId(), agentMsg);
        pgMemoryStore.save(agentMsg);

        // 8. 推送回复
        ReplyDTO reply = ReplyDTO.builder()
                .conversationId(msg.getConversationId())
                .receiverId(msg.getSenderId())
                .content(replyContent)
                .build();
        messageAdapter.sendReply(reply);

        log.info("Message processed: session={}, intent={}",
                msg.getConversationId(), intent.getIntentType());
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
