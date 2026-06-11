package com.autoreplay.core.llm;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 轻量级内存熔断器 —— 保护 LLM 调用在持续故障时快速失败。
 *
 * <h3>状态机</h3>
 * <pre>
 *   CLOSED ──连续失败达标──→ OPEN
 *     ↑                      │
 *     │ 试探成功              │ 冷却到期
 *     │                      ↓
 *     └──────────────── HALF_OPEN
 *           试探失败 → 回到 OPEN
 * </pre>
 *
 * <h3>使用方式</h3>
 * <pre>{@code
 * if (!circuitBreaker.allowRequest()) { return fallback(); }
 * try {
 *     doCall();
 *     circuitBreaker.recordSuccess();
 * } catch (Exception e) {
 *     circuitBreaker.recordFailure();
 *     return fallback();
 * }
 * }</pre>
 */
public class SimpleCircuitBreaker {

    private static final Logger log = LoggerFactory.getLogger(SimpleCircuitBreaker.class);

    private enum State { CLOSED, OPEN, HALF_OPEN }

    private final int failureThreshold;
    private final long cooldownMs;

    private final AtomicInteger consecutiveFailures = new AtomicInteger(0);
    private final AtomicLong lastFailureTimeMs = new AtomicLong(0);
    private final AtomicReference<State> state = new AtomicReference<>(State.CLOSED);

    /**
     * @param failureThreshold 连续失败多少次后打开熔断
     * @param cooldownSeconds  熔断打开后冷却多少秒进入半开状态
     */
    public SimpleCircuitBreaker(int failureThreshold, int cooldownSeconds) {
        this.failureThreshold = failureThreshold;
        this.cooldownMs = cooldownSeconds * 1000L;
    }

    /**
     * 检查当前是否允许请求通过。
     *
     * <ul>
     *   <li>CLOSED — 直接放行</li>
     *   <li>OPEN — 检查冷却时间。到期则转 HALF_OPEN 并放行；未到期则拒绝</li>
     *   <li>HALF_OPEN — 拒绝（同一时刻只允许一个试探请求，由放行后状态自然控制）</li>
     * </ul>
     */
    public boolean allowRequest() {
        State current = state.get();

        if (current == State.CLOSED) {
            return true;
        }

        if (current == State.OPEN) {
            long elapsed = System.currentTimeMillis() - lastFailureTimeMs.get();
            if (elapsed >= cooldownMs) {
                // 冷却到期，转 HALF_OPEN 并允许试探
                if (state.compareAndSet(State.OPEN, State.HALF_OPEN)) {
                    log.info("Circuit breaker: OPEN → HALF_OPEN (cooldown elapsed)");
                    return true;
                }
                // CAS 失败说明其他线程抢先了，退回到 OPEN 处理
                return false;
            }
            // 冷却未到期，快速失败
            log.debug("Circuit breaker OPEN, request rejected ({}ms remaining)",
                    cooldownMs - elapsed);
            return false;
        }

        // HALF_OPEN: 已有试探请求在进行中，拒绝后续请求
        return false;
    }

    /**
     * 记录一次成功调用。连续失败计数归零，状态回到 CLOSED。
     */
    public void recordSuccess() {
        consecutiveFailures.set(0);
        State prev = state.getAndSet(State.CLOSED);
        if (prev != State.CLOSED) {
            log.info("Circuit breaker: {} → CLOSED (probe succeeded)", prev);
        }
    }

    /**
     * 记录一次失败调用。连续失败达到阈值则打开熔断。
     */
    public void recordFailure() {
        int failures = consecutiveFailures.incrementAndGet();
        lastFailureTimeMs.set(System.currentTimeMillis());

        if (failures >= failureThreshold && state.get() != State.OPEN) {
            if (state.compareAndSet(State.CLOSED, State.OPEN)
                    || state.compareAndSet(State.HALF_OPEN, State.OPEN)) {
                log.warn("Circuit breaker: → OPEN after {} consecutive failures", failures);
            }
        }
    }

    /**
     * 暴露当前状态供监控/日志使用。
     */
    public String getState() {
        return state.get().name();
    }

    /**
     * 重置熔断器到 CLOSED 状态（供手动恢复或测试使用）。
     */
    public void reset() {
        consecutiveFailures.set(0);
        lastFailureTimeMs.set(0);
        state.set(State.CLOSED);
        log.info("Circuit breaker manually reset to CLOSED");
    }
}
