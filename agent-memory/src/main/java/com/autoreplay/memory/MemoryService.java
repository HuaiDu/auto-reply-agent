package com.autoreplay.memory;

import com.autoreplay.memory.entity.Message;

import java.util.List;

/**
 * 对话记忆管理接口。
 * 短期记忆由 Redis 实现，长期记忆由 PostgreSQL 实现。
 */
public interface MemoryService {

    /** 获取会话最近 N 轮对话上下文 */
    List<Message> getContext(String sessionId);

    /** 追加一条消息到记忆 */
    void append(String sessionId, Message message);

    /** 获取指定轮数上下文 */
    List<Message> getContext(String sessionId, int maxRounds);

    /** 获取会话的对话摘要（滑动窗口之前的压缩内容） */
    String getSummary(String sessionId);

    /** 保存会话的对话摘要 */
    void saveSummary(String sessionId, String summary);
}
