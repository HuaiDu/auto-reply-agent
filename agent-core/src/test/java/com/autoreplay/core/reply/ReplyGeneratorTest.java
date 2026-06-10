package com.autoreplay.core.reply;

import com.autoreplay.core.llm.LLMProvider;
import com.autoreplay.core.llm.LLMResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ReplyGeneratorTest {

    private ReplyGenerator generator;

    @BeforeEach
    void setUp() {
        LLMProvider stubProvider = new LLMProvider() {
            @Override
            public LLMResponse chat(String sp, List<Map<String, String>> h,
                                     String msg, List<Map<String, Object>> fds) {
                return LLMResponse.builder()
                        .content("您好，根据查询结果，您的请假申请目前正在部门经理审批环节，预计1-2个工作日内完成。")
                        .functionCall(false)
                        .build();
            }
            @Override
            public String providerName() { return "stub"; }
        };
        generator = new ReplyGenerator(stubProvider);
    }

    @Test
    void shouldGeneratePersonifiedReply() {
        String reply = generator.generate(
                "我的请假审批到哪了？",
                "IN_PROGRESS: 部门经理审批中",
                List.of()
        );
        assertThat(reply).isNotEmpty();
        assertThat(reply).contains("部门经理");
    }

    @Test
    void shouldHandleEmptyToolResult() {
        String reply = generator.generate(
                "今天天气怎么样？", "", List.of());
        assertThat(reply).isNotEmpty();
    }

    @Test
    void shouldHandleNullToolResult() {
        String reply = generator.generate(
                "你好", null, List.of());
        assertThat(reply).isNotEmpty();
    }
}
