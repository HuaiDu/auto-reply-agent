package com.autoreplay.core.reply;

import com.autoreplay.core.llm.LLMProvider;
import com.autoreplay.core.llm.LLMResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * 拟人化回复生成器。
 */
@Service
public class ReplyGenerator {

    private static final Logger log = LoggerFactory.getLogger(ReplyGenerator.class);

    private static final String REPLY_PROMPT = """
            You are a helpful, warm, and professional enterprise assistant.
            Your tone should be:
            - Friendly but professional
            - Concise (within 3-5 sentences)
            - Actionable: tell the user what to expect next

            Reply in Chinese (中文).
            """;

    private final LLMProvider llmProvider;

    public ReplyGenerator(LLMProvider llmProvider) {
        this.llmProvider = llmProvider;
    }

    public String generate(String userMessage, String toolResult,
                           List<Map<String, String>> history) {
        String prompt = buildPrompt(userMessage, toolResult);
        LLMResponse response = llmProvider.chat(
                REPLY_PROMPT, history, prompt, List.of());
        return response.getContent();
    }

    private String buildPrompt(String userMessage, String toolResult) {
        StringBuilder sb = new StringBuilder();
        sb.append("用户消息: ").append(userMessage).append("\n\n");

        if (toolResult != null && !toolResult.isEmpty()) {
            sb.append("系统查询结果: ").append(toolResult).append("\n\n");
            sb.append("请根据以上查询结果，生成一个自然、有帮助的回复。");
        } else {
            sb.append("这是一个无需查询系统的问题，请直接友好地回复用户。");
        }

        return sb.toString();
    }
}
