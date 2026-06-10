package com.autoreplay.core.intent;

import com.autoreplay.core.llm.LLMProvider;
import com.autoreplay.core.llm.LLMResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class IntentEngineTest {

    private IntentEngine intentEngine;

    @BeforeEach
    void setUp() {
        LLMProvider stubProvider = new LLMProvider() {
            @Override
            public LLMResponse chat(String sp, List<Map<String, String>> h,
                                     String msg, List<Map<String, Object>> fds) {
                if (msg.contains("请假")) {
                    return LLMResponse.builder()
                            .content("APPROVAL")
                            .functionCall(true)
                            .functionName("leave_query")
                            .functionParams(Map.of("userId", "test-user"))
                            .build();
                }
                return LLMResponse.builder()
                        .content("CHITCHAT")
                        .functionCall(false)
                        .build();
            }
            @Override
            public String providerName() { return "stub"; }
        };
        intentEngine = new IntentEngine(stubProvider);
    }

    @Test
    void shouldDetectApprovalIntent() {
        IntentResult result = intentEngine.classify(
                "我的请假审批到哪了？", List.of(), List.of());
        assertThat(result.getIntentType()).isEqualTo("APPROVAL");
        assertThat(result.isNeedTool()).isTrue();
        assertThat(result.getSuggestedTool()).isEqualTo("leave_query");
    }

    @Test
    void shouldDetectChitchatIntent() {
        IntentResult result = intentEngine.classify("你好啊", List.of(), List.of());
        assertThat(result.getIntentType()).isEqualTo("CHITCHAT");
        assertThat(result.isNeedTool()).isFalse();
    }

    @Test
    void shouldFallbackToTextInferenceForWorkOrder() {
        IntentResult result = intentEngine.classify(
                "我要报修一个工单故障", List.of(), List.of());
        assertThat(result.getIntentType()).isEqualTo("WORK_ORDER");
    }

    @Test
    void shouldFallbackToTextInferenceForEscalate() {
        IntentResult result = intentEngine.classify(
                "转人工客服", List.of(), List.of());
        assertThat(result.getIntentType()).isEqualTo("ESCALATE");
    }

    @Test
    void shouldFallbackToTextInferenceForFaq() {
        IntentResult result = intentEngine.classify(
                "请问公司加班政策是什么？", List.of(), List.of());
        assertThat(result.getIntentType()).isEqualTo("FAQ");
    }
}
