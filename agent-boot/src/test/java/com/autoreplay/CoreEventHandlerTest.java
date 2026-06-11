package com.autoreplay;

import com.autoreplay.adapter.router.MessageRouter;
import com.autoreplay.adapter.router.RateLimiter;
import com.autoreplay.adapter.spi.MessageAdapter;
import com.autoreplay.core.dto.MessageDTO;
import com.autoreplay.core.dto.ReplyDTO;
import com.autoreplay.core.event.MessageReceivedEvent;
import com.autoreplay.core.intent.IntentEngine;
import com.autoreplay.core.intent.IntentResult;
import com.autoreplay.core.llm.LLMProvider;
import com.autoreplay.core.llm.LLMResponse;
import com.autoreplay.core.reply.ReplyGenerator;
import com.autoreplay.core.security.ContentFilter;
import com.autoreplay.memory.ContextTrimmer;
import com.autoreplay.memory.MemoryService;
import com.autoreplay.memory.PgMemoryStore;
import com.autoreplay.memory.entity.Message;
import com.autoreplay.tool.dispatcher.ToolDispatcher;
import com.autoreplay.tool.dispatcher.ToolRegistry;
import com.autoreplay.tool.spi.ToolResult;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class CoreEventHandlerTest {

    @Test
    void shouldDropFilteredMessagesBeforeMemoryLlmToolsAndReply() {
        CountingIntentEngine intentEngine = new CountingIntentEngine();
        CountingReplyGenerator replyGenerator = new CountingReplyGenerator();
        CountingToolDispatcher toolDispatcher = new CountingToolDispatcher();
        CountingMemoryService memoryService = new CountingMemoryService();
        CountingPgMemoryStore pgMemoryStore = new CountingPgMemoryStore();
        CountingAdapter adapter = new CountingAdapter();
        CoreEventHandler handler = new CoreEventHandler(
                intentEngine,
                replyGenerator,
                toolDispatcher,
                memoryService,
                pgMemoryStore,
                new ContentFilter(List.of("敏感词"), true),
                new ContextTrimmer(4_000, stubLlmProvider()),
                List.of(adapter),
                new MessageRouter(new RateLimiter(10), false, Set.of()));

        MessageDTO message = MessageDTO.builder()
                .messageId("m-1")
                .conversationId("c-1")
                .senderId("u-1")
                .content("这里有敏感词")
                .messageType("text")
                .platform("test")
                .timestamp(Instant.now())
                .build();

        handler.handleMessage(new MessageReceivedEvent(this, message));

        assertThat(memoryService.appendCount).isZero();
        assertThat(pgMemoryStore.saveCount).isZero();
        assertThat(intentEngine.callCount).isZero();
        assertThat(toolDispatcher.dispatchCount).isZero();
        assertThat(replyGenerator.callCount).isZero();
        assertThat(adapter.sendCount).isZero();
    }

    private static LLMProvider stubLlmProvider() {
        return new LLMProvider() {
            @Override
            public LLMResponse chat(String systemPrompt,
                                    List<Map<String, String>> history,
                                    String userMessage,
                                    List<Map<String, Object>> functionDefs) {
                return LLMResponse.builder().content("ok").build();
            }

            @Override
            public String providerName() {
                return "stub";
            }
        };
    }

    private static class CountingIntentEngine extends IntentEngine {
        int callCount;

        CountingIntentEngine() {
            super(stubLlmProvider());
        }

        @Override
        public IntentResult classify(String userMessage,
                                     List<Map<String, String>> history,
                                     List<Map<String, Object>> availableTools) {
            callCount++;
            return IntentResult.builder()
                    .intentType("CHITCHAT")
                    .confidence(0.9)
                    .needTool(false)
                    .build();
        }
    }

    private static class CountingReplyGenerator extends ReplyGenerator {
        int callCount;

        CountingReplyGenerator() {
            super(stubLlmProvider());
        }

        @Override
        public String generate(String userMessage,
                               String toolResult,
                               List<Map<String, String>> history) {
            callCount++;
            return "reply";
        }
    }

    private static class CountingToolDispatcher extends ToolDispatcher {
        int dispatchCount;

        CountingToolDispatcher() {
            super(new ToolRegistry(List.of()), 0, 1);
        }

        @Override
        public ToolResult dispatch(String toolName, Map<String, Object> params) {
            dispatchCount++;
            return ToolResult.ok("tool-result", 1);
        }

        @Override
        public List<Map<String, Object>> getAvailableTools() {
            return List.of();
        }
    }

    private static class CountingMemoryService implements MemoryService {
        int appendCount;

        @Override
        public List<Message> getContext(String sessionId) {
            return new ArrayList<>();
        }

        @Override
        public void append(String sessionId, Message message) {
            appendCount++;
        }

        @Override
        public List<Message> getContext(String sessionId, int maxRounds) {
            return new ArrayList<>();
        }

        @Override
        public String getSummary(String sessionId) {
            return "";
        }

        @Override
        public void saveSummary(String sessionId, String summary) {
        }
    }

    private static class CountingPgMemoryStore extends PgMemoryStore {
        int saveCount;

        CountingPgMemoryStore() {
            super(null);
        }

        @Override
        public void save(Message message) {
            saveCount++;
        }
    }

    private static class CountingAdapter implements MessageAdapter {
        int sendCount;

        @Override
        public MessageDTO parse(String rawPayload) {
            return null;
        }

        @Override
        public boolean verifySignature(String payload, String signature,
                                       String timestamp) {
            return true;
        }

        @Override
        public void sendReply(ReplyDTO reply) {
            sendCount++;
        }

        @Override
        public String platform() {
            return "test";
        }
    }
}
