package com.autoreplay.core.reply;

import com.autoreplay.core.llm.LLMProvider;
import com.autoreplay.core.llm.LLMResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * 拟人化回复生成器 —— 将用户消息 + 工具执行结果 + 历史上下文组合为自然的中文回复。
 *
 * <p>工作方式：
 * <ol>
 *   <li>构建上下文 Prompt：用户消息 + 工具查询结果（如有）</li>
 *   <li>通过 LLM 将结构化数据转换为 3-5 句自然中文</li>
 *   <li>回复风格：友好、专业、可执行（告知用户下一步预期）</li>
 * </ol>
 *
 * <p>当 Tool 返回空结果时，直接以闲聊/FAQ 模式回复，
 * 不强行注入不存在的数据。
 */
@Service
public class ReplyGenerator {

    private static final Logger log = LoggerFactory.getLogger(ReplyGenerator.class);

    /** 回复风格 System Prompt —— 控制 LLM 输出的语气、长度、语言 */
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

    /**
     * 生成自然语言回复。
     *
     * <p>Prompt 结构：
     * <pre>
     * 用户消息: {userMessage}
     *
     * 系统查询结果: {toolResult}    ← 仅当 toolResult 非空时注入
     *
     * 请根据以上查询结果，生成一个自然、有帮助的回复。
     * </pre>
     *
     * @param userMessage 用户原始消息
     * @param toolResult  Tool 执行返回的数据（可为 null 或空串，表示无需工具）
     * @param history     历史对话上下文
     * @return 拟人化中文回复文本
     */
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
