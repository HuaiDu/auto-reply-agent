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
 * 基于 Redis List 的短期记忆实现。
 * Key: session:{sessionId}:context
 * TTL: 30 分钟（可配置）
 */
@Component
public class RedisMemoryStore implements MemoryService {

    private static final Logger log = LoggerFactory.getLogger(RedisMemoryStore.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final int DEFAULT_MAX_ROUNDS = 10;

    private final StringRedisTemplate redisTemplate;
    private final int ttlMinutes;

    public RedisMemoryStore(
            StringRedisTemplate redisTemplate,
            @Value("${app.memory.redis-ttl-minutes:30}") int ttlMinutes) {
        this.redisTemplate = redisTemplate;
        this.ttlMinutes = ttlMinutes;
    }

    @Override
    public List<Message> getContext(String sessionId) {
        return getContext(sessionId, DEFAULT_MAX_ROUNDS);
    }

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

    @Override
    public void append(String sessionId, Message message) {
        String key = "session:" + sessionId + ":context";
        try {
            String json = MAPPER.writeValueAsString(message);
            redisTemplate.opsForList().rightPush(key, json);
            redisTemplate.expire(key, ttlMinutes, TimeUnit.MINUTES);
            redisTemplate.opsForList().trim(key, -(DEFAULT_MAX_ROUNDS * 4), -1);
        } catch (JsonProcessingException e) {
            log.error("Failed to serialize message to Redis", e);
        }
    }
}
