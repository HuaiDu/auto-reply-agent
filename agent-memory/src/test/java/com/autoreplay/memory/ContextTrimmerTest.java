package com.autoreplay.memory;

import com.autoreplay.core.llm.LLMProvider;
import com.autoreplay.core.llm.LLMResponse;
import com.autoreplay.memory.entity.Message;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ContextTrimmerTest {

    private ContextTrimmer trimmer;

    @BeforeEach
    void setUp() {
        // Stub LLM 返回固定摘要
        LLMProvider stubLLM = new LLMProvider() {
            @Override
            public LLMResponse chat(String sp, List<Map<String, String>> h,
                                     String msg, List<Map<String, Object>> fds) {
                return LLMResponse.builder()
                        .content("摘要: 用户询问了多个技术问题。")
                        .functionCall(false)
                        .build();
            }
            @Override
            public String providerName() { return "stub"; }
        };
        trimmer = new ContextTrimmer(4000, stubLLM);
    }

    @Test
    void shouldReturnAllMessagesWhenUnderBudget() {
        List<Message> messages = createMessages(5, 10);
        TrimResult result = trimmer.trimWithSummary(messages, null);

        assertThat(result.hasSummary()).isFalse();
        assertThat(result.getRecentMessages()).hasSize(5);
        assertThat(result.isSummaryUpdated()).isFalse();
    }

    @Test
    void shouldCompressWhenOverBudget() {
        // 100 条长消息，远超 4000 token 预算
        List<Message> messages = createMessages(100, 200);
        TrimResult result = trimmer.trimWithSummary(messages, null);

        // 应该有摘要生成
        assertThat(result.hasSummary()).isTrue();
        assertThat(result.getSummary()).isNotEmpty();
        // 最近消息数应远少于总数
        assertThat(result.getRecentMessages().size())
                .isLessThan(messages.size());
        // 摘要需要持久化
        assertThat(result.isSummaryUpdated()).isTrue();
    }

    @Test
    void shouldHandleEmptyList() {
        TrimResult result = trimmer.trimWithSummary(List.of(), null);
        assertThat(result.getRecentMessages()).isEmpty();
        assertThat(result.hasSummary()).isFalse();
    }

    @Test
    void shouldKeepSingleHugeMessage() {
        List<Message> messages = createMessages(1, 10000);
        TrimResult result = trimmer.trimWithSummary(messages, null);
        // 单条超大消息也会保留（不丢失）
        assertThat(result.getRecentMessages()).hasSize(1);
    }

    @Test
    void shouldMergeExistingSummary() {
        List<Message> messages = createMessages(120, 200);
        String existingSummary = "之前的对话: 用户询问了请假流程。";

        TrimResult result = trimmer.trimWithSummary(messages, existingSummary);

        assertThat(result.hasSummary()).isTrue();
        assertThat(result.getSummary()).contains("摘要");
    }

    @Test
    void shouldEstimateChineseTokensCorrectly() {
        int tokens = ContextTrimmer.estimateTokens("你好世界");
        assertThat(tokens).isGreaterThan(0);
        // 4 个中文字符 → 约 2-3 tokens
        assertThat(tokens).isLessThan(5);
    }

    @Test
    void shouldEstimateEnglishTokensCorrectly() {
        int tokens = ContextTrimmer.estimateTokens("hello world");
        assertThat(tokens).isGreaterThan(0);
        // 11 个英文字符 → 约 2-3 tokens
        assertThat(tokens).isLessThan(5);
    }

    @Test
    void shouldEstimateNullAsZero() {
        assertThat(ContextTrimmer.estimateTokens(null)).isEqualTo(0);
        assertThat(ContextTrimmer.estimateTokens("")).isEqualTo(0);
    }

    // ---- 向后兼容的 trim() 方法测试 ----

    @Test
    void deprecatedTrimShouldPrependSummaryAsSystemMessage() {
        List<Message> messages = createMessages(100, 200);
        List<Message> result = trimmer.trim(messages);

        // 超过预算时，第一条消息是 system 角色的摘要
        assertThat(result).isNotEmpty();
        assertThat(result.get(0).getRole()).isEqualTo("system");
        assertThat(result.get(0).getContent()).contains("摘要");
    }

    private List<Message> createMessages(int count, int contentLength) {
        List<Message> msgs = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            msgs.add(Message.builder()
                    .sessionId("test")
                    .role(i % 2 == 0 ? "user" : "agent")
                    .content("A".repeat(contentLength))
                    .createdAt(Instant.now().plusSeconds(i))
                    .build());
        }
        return msgs;
    }
}
