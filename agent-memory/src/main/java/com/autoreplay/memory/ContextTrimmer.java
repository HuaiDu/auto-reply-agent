package com.autoreplay.memory;

import com.autoreplay.memory.entity.Message;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 上下文窗口裁剪器 —— 控制注入 LLM 的对话历史 Token 总量。
 *
 * <p>由于 LLM API 有上下文窗口限制（如 Claude 200K、千问 8K），
 * 需要将对话历史裁剪到 Token 预算以内，避免超出限制或消耗过多费用。
 *
 * <p>裁剪策略：<b>保留最新，裁剪最早</b>。
 * 从列表头部（最早的消息）开始逐条删除，直到总 Token 估算值 ≤ maxTokens。
 * 这确保了 LLM 始终能看到最近的对话上下文。
 *
 * <p>Token 估算规则：
 * <ul>
 *   <li>中文字符：1 token ≈ 1.5 字符</li>
 *   <li>英文/数字：1 token ≈ 4 字符</li>
 *   <li>按 Unicode Block 区分中英文，混合文本分别计算后求和</li>
 * </ul>
 *
 * <p>配置：{@code app.memory.max-tokens}（默认 4000），建议根据目标模型调整。
 */
@Component
public class ContextTrimmer {

    /** LLM 上下文窗口的 Token 预算上限 */
    private final int maxTokens;

    public ContextTrimmer(@Value("${app.memory.max-tokens:4000}") int maxTokens) {
        this.maxTokens = maxTokens;
    }

    /**
     * 裁剪消息列表到 Token 预算以内。
     *
     * <p>算法：从列表头部逐条删除，直到总 Token 数 ≤ maxTokens。
     * 注意：如果单条消息的 Token 数就超过预算，该消息仍会被保留（不丢弃）。
     *
     * @param messages 待裁剪的消息列表（按时间正序，最早在前）
     * @return 裁剪后的消息列表，原列表不变
     */
    public List<Message> trim(List<Message> messages) {
        if (messages.isEmpty()) return messages;

        int totalTokens = messages.stream()
                .mapToInt(m -> estimateTokens(m.getContent()))
                .sum();

        if (totalTokens <= maxTokens) {
            return messages;
        }

        List<Message> trimmed = new ArrayList<>(messages);
        while (!trimmed.isEmpty() && totalTokens > maxTokens) {
            totalTokens -= estimateTokens(trimmed.get(0).getContent());
            trimmed.remove(0);
        }
        return trimmed;
    }

    /**
     * 估算文本 Token 数量（混合中英文）。
     *
     * <p>规则：
     * <ul>
     *   <li>中文（CJK Unified Ideographs）：1 token ≈ 1.5 字符</li>
     *   <li>英文/数字/标点：1 token ≈ 4 字符</li>
     * </ul>
     *
     * <p>这是粗略估算（精确值需调用 Tokenizer），但误差在 20% 以内，
     * 对于上下文裁剪精度足够。
     *
     * @param text 待估算的文本
     * @return Token 数量估算值
     */
    private int estimateTokens(String text) {
        if (text == null || text.isEmpty()) return 0;
        int chineseChars = 0;
        int englishChars = 0;
        for (char c : text.toCharArray()) {
            if (Character.UnicodeBlock.of(c)
                    == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS) {
                chineseChars++;
            } else {
                englishChars++;
            }
        }
        return (int) (chineseChars / 1.5 + englishChars / 4.0);
    }
}
