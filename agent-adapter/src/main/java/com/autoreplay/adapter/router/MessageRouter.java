package com.autoreplay.adapter.router;

import com.autoreplay.core.dto.MessageDTO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.Set;

/**
 * 消息路由器：白名单过滤 + 限流 + 垃圾消息拦截。
 */
@Component
public class MessageRouter {

    private static final Logger log = LoggerFactory.getLogger(MessageRouter.class);

    private final RateLimiter rateLimiter;
    private final boolean whitelistEnabled;
    private final Set<String> whitelist;

    public MessageRouter(
            RateLimiter rateLimiter,
            @Value("${app.security.whitelist-enabled:true}") boolean whitelistEnabled,
            @Value("#{${app.security.whitelist-users:{}}}") Set<String> whitelist) {
        this.rateLimiter = rateLimiter;
        this.whitelistEnabled = whitelistEnabled;
        this.whitelist = whitelist != null ? whitelist : Collections.emptySet();
    }

    /**
     * 判断是否应该处理此消息。
     */
    public boolean shouldProcess(MessageDTO msg) {
        // 1. 白名单校验
        if (whitelistEnabled && !whitelist.isEmpty()
                && !whitelist.contains(msg.getSenderId())) {
            log.debug("Message rejected by whitelist: sender={}", msg.getSenderId());
            return false;
        }

        // 2. 限流
        if (!rateLimiter.tryAcquire(msg.getSenderId())) {
            log.warn("Message rate-limited: sender={}", msg.getSenderId());
            return false;
        }

        return true;
    }
}
