package com.autoreplay.adapter.router;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimiterTest {

    private RateLimiter rateLimiter;

    @BeforeEach
    void setUp() {
        rateLimiter = new RateLimiter(3);
    }

    @Test
    void shouldAllowRequestsWithinLimit() {
        assertThat(rateLimiter.tryAcquire("user-1")).isTrue();
        assertThat(rateLimiter.tryAcquire("user-1")).isTrue();
        assertThat(rateLimiter.tryAcquire("user-1")).isTrue();
    }

    @Test
    void shouldRejectRequestsOverLimit() {
        rateLimiter.tryAcquire("user-2");
        rateLimiter.tryAcquire("user-2");
        rateLimiter.tryAcquire("user-2");
        assertThat(rateLimiter.tryAcquire("user-2")).isFalse();
    }

    @Test
    void shouldTrackUsersIndependently() {
        for (int i = 0; i < 4; i++) rateLimiter.tryAcquire("user-a");
        assertThat(rateLimiter.tryAcquire("user-a")).isFalse();
        assertThat(rateLimiter.tryAcquire("user-b")).isTrue();
    }

    @Test
    void shouldUseConstructorParam() {
        RateLimiter strict = new RateLimiter(1);
        assertThat(strict.tryAcquire("u1")).isTrue();
        assertThat(strict.tryAcquire("u1")).isFalse();
    }
}
