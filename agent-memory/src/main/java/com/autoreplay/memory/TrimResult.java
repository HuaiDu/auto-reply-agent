package com.autoreplay.memory;

import com.autoreplay.memory.entity.Message;

import java.util.List;

/**
 * 上下文裁剪结果 —— 滑动窗口 + 摘要压缩的输出。
 *
 * <p>替代简单丢弃旧消息的策略，改为：
 * <ul>
 *   <li>保留最近 N 条完整消息（滑动窗口）</li>
 *   <li>将超出窗口的旧消息压缩为一段摘要文本</li>
 *   <li>LLM 同时看到摘要 + 最近消息，兼顾 Token 预算与上下文连续性</li>
 * </ul>
 */
public class TrimResult {

    /** 历史对话的 LLM 压缩摘要（可能为 null，表示无需摘要） */
    private final String summary;

    /** 滑动窗口内保留的最近消息（完整内容） */
    private final List<Message> recentMessages;

    /** 裁剪后的总 Token 估算值（摘要 + 最近消息） */
    private final int totalTokens;

    /** 是否需要更新摘要（新产生了超出窗口的消息需要合并） */
    private final boolean summaryUpdated;

    public TrimResult(String summary, List<Message> recentMessages,
                      int totalTokens, boolean summaryUpdated) {
        this.summary = summary;
        this.recentMessages = recentMessages;
        this.totalTokens = totalTokens;
        this.summaryUpdated = summaryUpdated;
    }

    /** 无摘要，消息均在预算内 */
    public static TrimResult noCompress(List<Message> messages, int tokens) {
        return new TrimResult(null, messages, tokens, false);
    }

    /** 有摘要，旧消息已压缩 */
    public static TrimResult compressed(String summary, List<Message> recent,
                                         int tokens, boolean updated) {
        return new TrimResult(summary, recent, tokens, updated);
    }

    // ---- getters ----

    public String getSummary() { return summary; }
    public List<Message> getRecentMessages() { return recentMessages; }
    public int getTotalTokens() { return totalTokens; }
    public boolean isSummaryUpdated() { return summaryUpdated; }
    public boolean hasSummary() { return summary != null && !summary.isEmpty(); }
}
