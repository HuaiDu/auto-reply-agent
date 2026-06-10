package com.autoreplay.memory;

import com.autoreplay.memory.entity.Message;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.ListOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 基于 Redis List 的短期记忆实现 —— {@link MemoryService} 的核心实现。
 *
 * <p>数据模型：
 * <ul>
 *   <li><b>Key</b>: {@code session:{sessionId}:context}</li>
 *   <li><b>数据结构</b>: Redis List（FIFO），每条消息序列化为 JSON 后 {@code RPUSH}</li>
 *   <li><b>TTL</b>: 30 分钟（通过 {@code app.memory.redis-ttl-minutes} 可配置），
 *       每次 {@code append} 时刷新过期时间</li>
 *   <li><b>容量</b>: 最多保留最近 40 条消息（10 轮 × 4 条/轮），
 *       超出部分通过 {@code LTRIM} 自动裁剪</li>
 * </ul>
 *
 * <p>读取策略：
 * <ul>
 *   <li>{@code getContext(sessionId)} → 返回最近 10 轮（约 20-40 条消息）</li>
 *   <li>{@code getContext(sessionId, maxRounds)} → 返回指定轮数</li>
 *   <li>新会话（Redis 中无数据）→ 返回空列表，不抛异常</li>
 * </ul>
 *
 * <p>序列化失败处理：单条消息反序列化失败仅记录 warn 日志并跳过，
 * 不影响其他消息的正常读取。写入失败记录 error 日志但不阻断主流程。
 */
@Component
public class RedisMemoryStore implements MemoryService {

    private static final Logger log = LoggerFactory.getLogger(RedisMemoryStore.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** 默认读取最近 10 轮对话 */
    private static final int DEFAULT_MAX_ROUNDS = 10;

    private final StringRedisTemplate redisTemplate;
    /** 会话缓存的 TTL（分钟），默认 30 分钟 */
    private final int ttlMinutes;

    public RedisMemoryStore(
            StringRedisTemplate redisTemplate,
            @Value("${app.memory.redis-ttl-minutes:30}") int ttlMinutes) {
        this.redisTemplate = redisTemplate;
        this.ttlMinutes = ttlMinutes;
    }

    /**
     * 获取会话上下文（默认最近 10 轮）。
     *
     * <p>从 Redis List 尾部读取最近 maxRounds 条消息，反序列化为 {@link Message} 列表。
     * 返回的消息顺序为时间正序（最早 → 最新）。
     *
     * @param sessionId 会话 ID（对应 IM 的 conversationId）
     * @return 历史消息列表，新会话返回空列表
     */
    @Override
    public List<Message> getContext(String sessionId) {
        return getContext(sessionId, DEFAULT_MAX_ROUNDS);
    }

    /**
     * 获取指定轮数的会话上下文。
     *
     * @param sessionId 会话 ID
     * @param maxRounds 最大轮数
     * @return 历史消息列表
     */
    @Override
    public List<Message> getContext(String sessionId, int maxRounds) {
        String key = "session:" + sessionId + ":context";
        ListOperations<String, String> ops = redisTemplate.opsForList();
        List<String> rawMessages = ops.range(key, -maxRounds, -1);

        if (rawMessages == null || rawMessages.isEmpty()) {
            return List.of();
        }

        List<Message> messages = new ArrayList<>();
        for (String raw : rawMessages) {
            try {
                messages.add(MAPPER.readValue(raw, Message.class));
            } catch (JsonProcessingException e) {
                log.warn("Failed to deserialize message from Redis", e);
            }
        }
        return messages;
    }

    /**
     * 获取会话摘要。
     *
     * @param sessionId 会话 ID
     * @return 摘要文本，无摘要返回 null
     */
    @Override
    public String getSummary(String sessionId) {
        String key = "session:" + sessionId + ":summary";
        return redisTemplate.opsForValue().get(key);
    }

    /**
     * 保存会话摘要。
     *
     * @param sessionId 会话 ID
     * @param summary   摘要文本
     */
    @Override
    public void saveSummary(String sessionId, String summary) {
        String key = "session:" + sessionId + ":summary";
        redisTemplate.opsForValue().set(key, summary, ttlMinutes, TimeUnit.MINUTES);
    }

    /**
     * 追加消息到会话上下文尾部。
     *
     * <p>操作序列（原子性由 Redis 单线程模型保证）：
     * <ol>
     *   <li>{@code RPUSH} — 追加 JSON 序列化后的消息到 List 尾部</li>
     *   <li>{@code EXPIRE} — 刷新 Key 的 TTL</li>
     *   <li>{@code LTRIM} — 保留尾部 40 条，超出部分自动裁剪</li>
     * </ol>
     *
     * @param sessionId 会话 ID
     * @param message   待追加的消息实体
     */
    @Override
    public void append(String sessionId, Message message) {
        String key = "session:" + sessionId + ":context";
        try {
            String json = MAPPER.writeValueAsString(message);
            redisTemplate.opsForList().rightPush(key, json);
            redisTemplate.expire(key, ttlMinutes, TimeUnit.MINUTES);
            // 裁剪到最近 40 条（10 轮 × 4 条/轮），防止 Redis 内存无限增长
            redisTemplate.opsForList().trim(key, -(DEFAULT_MAX_ROUNDS * 4), -1);
        } catch (JsonProcessingException e) {
            log.error("Failed to serialize message to Redis", e);
        }
    }
}
