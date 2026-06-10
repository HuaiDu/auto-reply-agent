package com.autoreplay.adapter.router;

import com.autoreplay.core.dto.MessageDTO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.Set;

/**
 * 消息路由器 —— 白名单过滤 + 令牌桶限流的双层防护。
 *
 * <p>两层过滤按序执行：
 * <ol>
 *   <li><b>白名单校验</b>（可配置开关）
 *     <ul>
 *       <li>开关关闭 → 跳过白名单，所有用户可访问</li>
 *       <li>白名单为空 → 视为不限制，所有用户可访问</li>
 *       <li>白名单有值 → 仅白名单内用户的 senderId 可通过</li>
 *     </ul>
 *   </li>
 *   <li><b>令牌桶限流</b>（由 {@link RateLimiter} 实现）
 *     <ul>
 *       <li>每用户每分钟 N 次（默认 30 次）</li>
 *       <li>超频请求直接拒绝，返回 false</li>
 *     </ul>
 *   </li>
 * </ol>
 *
 * <p>配置项：
 * <ul>
 *   <li>{@code app.security.whitelist-enabled} — 是否启用白名单（默认 true）</li>
 *   <li>{@code app.security.whitelist-users} — 白名单用户 ID 集合</li>
 *   <li>{@code app.security.rate-limit-per-minute} — 每分钟请求上限（默认 30）</li>
 * </ul>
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
     * 双层过滤：白名单 → 限流。
     *
     * <p>任一层拦截即返回 false，调用方应丢弃该消息。
     *
     * @param msg 标准化消息对象
     * @return true 表示放行，false 表示拦截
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
