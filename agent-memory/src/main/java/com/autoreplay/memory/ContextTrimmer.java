package com.autoreplay.memory;

import com.autoreplay.core.llm.LLMProvider;
import com.autoreplay.core.llm.LLMResponse;
import com.autoreplay.memory.entity.Message;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 上下文窗口裁剪器 —— 滑动窗口 + 摘要压缩。
 *
 * <h3>为什么不用简单删除策略？</h3>
 * <p>直接删除旧消息会永久丢失早期对话中的关键信息（如用户身份、初始诉求），
 * 导致 Agent 在多轮对话中「痴呆」。摘要压缩在控制 Token 的同时保留信息密度。
 *
 * <h3>算法</h3>
 * <ol>
 *   <li>估算全量消息 Token 数</li>
 *   <li>若 ≤ maxTokens → 不压缩，返回全量消息</li>
 *   <li>若 > maxTokens →
 *     <ul>
 *       <li>找到最近 N 条消息使它们的 Token 数 ≤ 60% 预算（保留完整内容）</li>
 *       <li>剩余旧消息 + 已有摘要 → 调用 LLM 生成新摘要</li>
 *       <li>返回: 新摘要 + 最近 N 条消息</li>
 *     </ul>
 *   </li>
 * </ol>
 *
 * <p>配置：{@code app.memory.max-tokens}（默认 4000），建议根据目标模型调整。
 */
@Component
public class ContextTrimmer {

    private static final Logger log = LoggerFactory.getLogger(ContextTrimmer.class);

    /** 用于生成摘要的 LLM Prompt */
    private static final String SUMMARY_PROMPT = """
            You are a conversation summarizer for an enterprise IM assistant.
            Summarize the conversation history below in Chinese, keeping:
            - User's key questions and requests
            - Decisions made, actions taken, or system queries performed
            - Important facts, numbers, or names mentioned
            - Any unresolved issues or pending actions

            Write a concise summary (within 200 tokens). Use bullet points in Chinese.
            If an existing summary is provided, merge it with the new information
            into a single coherent summary.

            [Existing Summary]
            %s

            [Recent Messages to Summarize]
            %s
            """;

    /** LLM 上下文窗口的 Token 预算上限 */
    private final int maxTokens;
    /** 最近消息保留比例（预算的百分之多少留给完整消息） */
    private static final double RECENT_RATIO = 0.6;

    private final LLMProvider llmProvider;

    public ContextTrimmer(
            @Value("${app.memory.max-tokens:4000}") int maxTokens,
            LLMProvider llmProvider) {
        this.maxTokens = maxTokens;
        this.llmProvider = llmProvider;
    }

    /**
     * 保留旧的 trim 签名（向后兼容），内部委托到 trimWithSummary。
     *
     * @deprecated 请使用 {@link #trimWithSummary(List, String)} 以启用摘要压缩
     */
    @Deprecated
    public List<Message> trim(List<Message> messages) {
        TrimResult result = trimWithSummary(messages, null);
        List<Message> combined = new ArrayList<>();
        if (result.hasSummary()) {
            // 摘要作为 system 消息插入最前
            combined.add(Message.builder()
                    .sessionId(messages.isEmpty() ? "" : messages.get(0).getSessionId())
                    .role("system")
                    .content("[对话历史摘要]\n" + result.getSummary())
                    .build());
        }
        combined.addAll(result.getRecentMessages());
        return combined;
    }

    /**
     * 对消息列表执行滑动窗口 + 摘要压缩。
     *
     * <p>这是推荐使用的方法。相比 {@link #trim}，它显式返回摘要，
     * 调用方可以将摘要注入为独立的 system 消息，语义更清晰。
     *
     * @param messages        全量历史消息（按时间正序，最早在前）
     * @param existingSummary 已有的对话摘要（可为 null，首次调用无摘要）
     * @return TrimResult，包含摘要文本、最近消息、Token 统计、是否需要持久化摘要
     */
    public TrimResult trimWithSummary(List<Message> messages, String existingSummary) {
        if (messages.isEmpty()) {
            return TrimResult.noCompress(messages, 0);
        }

        int totalTokens = messages.stream()
                .mapToInt(m -> estimateTokens(m.getContent()))
                .sum();

        // Token 未超预算 → 不压缩，全量返回
        if (totalTokens <= maxTokens) {
            return TrimResult.noCompress(messages, totalTokens);
        }

        // Token 超出预算 → 找到最近消息的分割点
        int recentBudget = (int) (maxTokens * RECENT_RATIO);
        int splitIdx = findSplitIndex(messages, recentBudget);

        // 分割：待压缩的旧消息 + 保留的最近消息
        List<Message> toSummarize = messages.subList(0, splitIdx);
        List<Message> recent = new ArrayList<>(messages.subList(splitIdx, messages.size()));

        // 调用 LLM 生成摘要
        String oldSummary = existingSummary != null ? existingSummary : "(无)";
        String messagesText = formatMessagesForSummary(toSummarize);
        String prompt = String.format(SUMMARY_PROMPT, oldSummary, messagesText);

        try {
            LLMResponse response = llmProvider.chat(
                    "You are a helpful assistant that summarizes conversations.",
                    List.of(), prompt, List.of());
            String newSummary = response.getContent();

            if (newSummary == null || newSummary.isEmpty()) {
                // LLM 失败 → 降级到纯文本拼接
                newSummary = fallbackSummary(toSummarize, existingSummary);
            }

            int recentTokens = recent.stream()
                    .mapToInt(m -> estimateTokens(m.getContent())).sum();
            int summaryTokens = estimateTokens(newSummary);

            log.debug("Context trimmed: {} messages → summary({}t) + {} recent({}t)",
                    messages.size(), summaryTokens, recent.size(), recentTokens);

            return TrimResult.compressed(newSummary, recent,
                    summaryTokens + recentTokens, true);

        } catch (Exception e) {
            log.error("Summary generation failed, falling back to text splice", e);
            String fallback = fallbackSummary(toSummarize, existingSummary);
            int recentTokens = recent.stream()
                    .mapToInt(m -> estimateTokens(m.getContent())).sum();
            return TrimResult.compressed(fallback, recent,
                    estimateTokens(fallback) + recentTokens, true);
        }
    }

    /**
     * 找到最近消息的分割索引。
     * 从尾部向前累计 Token，直到达到 recentBudget 为止。
     *
     * @param messages     全量消息列表
     * @param recentBudget 最近消息的 Token 预算
     * @return 分割点索引（索引之前的消息需要压缩，索引及之后的消息完整保留）
     */
    private int findSplitIndex(List<Message> messages, int recentBudget) {
        int accumulated = 0;
        for (int i = messages.size() - 1; i >= 0; i--) {
            accumulated += estimateTokens(messages.get(i).getContent());
            if (accumulated > recentBudget) {
                return Math.min(i + 1, messages.size() - 1);
            }
        }
        return 0; // 所有消息都 fit 在预算内
    }

    /**
     * 将消息列表格式化为 LLM 摘要输入。
     */
    private String formatMessagesForSummary(List<Message> messages) {
        StringBuilder sb = new StringBuilder();
        for (Message m : messages) {
            sb.append("[").append(m.getRole()).append("]: ")
                    .append(m.getContent()).append("\n");
        }
        return sb.toString();
    }

    /**
     * LLM 不可用时的摘要降级方案：拼接消息关键词。
     */
    private String fallbackSummary(List<Message> toSummarize,
                                    String existingSummary) {
        StringBuilder sb = new StringBuilder();
        if (existingSummary != null && !existingSummary.isEmpty()) {
            sb.append(existingSummary).append("\n---\n");
        }
        sb.append("历史对话摘要（共 ").append(toSummarize.size()).append(" 条消息）:\n");
        for (Message m : toSummarize) {
            String snippet = m.getContent().length() > 80
                    ? m.getContent().substring(0, 80) + "..."
                    : m.getContent();
            String role = "user".equals(m.getRole()) ? "用户" : "助手";
            sb.append("- ").append(role).append(": ").append(snippet).append("\n");
        }
        return sb.toString();
    }

    /**
     * 估算文本 Token 数量（混合中英文）。
     *
     * <p>规则：
     * <ul>
     *   <li>中文（CJK Unified Ideographs）：1 token ≈ 1.5 字符</li>
     *   <li>英文/数字/标点：1 token ≈ 4 字符</li>
     * </ul>
     */
    public static int estimateTokens(String text) {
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
