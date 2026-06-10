package com.autoreplay.adapter.router;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 基于内存的令牌桶限流器。
 * 后续规模增长可替换为 Redis 实现。
 */
@Component
public class RateLimiter {

    private final int maxRequestsPerMinute;
    private final ConcurrentMap<String, AtomicInteger> counters = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, Long> resetTimes = new ConcurrentHashMap<>();

    public RateLimiter(
            @Value("${app.security.rate-limit-per-minute:30}") int maxRequestsPerMinute) {
        this.maxRequestsPerMinute = maxRequestsPerMinute;
    }

    public boolean tryAcquire(String userId) {
        long now = System.currentTimeMillis();
        long minuteStart = now - (now % 60_000);

        Long lastReset = resetTimes.get(userId);
        if (lastReset == null || lastReset < minuteStart) {
            resetTimes.put(userId, minuteStart);
            counters.put(userId, new AtomicInteger(1));
            return true;
        }

        AtomicInteger counter = counters.computeIfAbsent(userId,
                k -> new AtomicInteger(0));
        return counter.incrementAndGet() <= maxRequestsPerMinute;
    }
}
