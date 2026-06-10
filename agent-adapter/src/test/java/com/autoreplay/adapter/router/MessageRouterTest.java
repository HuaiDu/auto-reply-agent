package com.autoreplay.adapter.router;

import com.autoreplay.core.dto.MessageDTO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class MessageRouterTest {

    private MessageRouter router;
    private Set<String> whitelist;

    @BeforeEach
    void setUp() {
        RateLimiter rateLimiter = new RateLimiter(5);
        whitelist = Set.of("whitelisted-user");
        router = new MessageRouter(rateLimiter, true, whitelist);
    }

    @Test
    void shouldAcceptWhitelistedUser() {
        MessageDTO msg = MessageDTO.builder()
                .messageId("m1").senderId("whitelisted-user")
                .content("hello").timestamp(Instant.now()).build();
        assertThat(router.shouldProcess(msg)).isTrue();
    }

    @Test
    void shouldRejectNonWhitelistedUserWhenEnabled() {
        MessageDTO msg = MessageDTO.builder()
                .messageId("m2").senderId("unknown-user")
                .content("spam").timestamp(Instant.now()).build();
        assertThat(router.shouldProcess(msg)).isFalse();
    }

    @Test
    void shouldAcceptAllWhenWhitelistDisabled() {
        MessageRouter openRouter = new MessageRouter(
                new RateLimiter(5), false, Set.of());
        MessageDTO msg = MessageDTO.builder()
                .messageId("m3").senderId("anyone")
                .content("hi").timestamp(Instant.now()).build();
        assertThat(openRouter.shouldProcess(msg)).isTrue();
    }

    @Test
    void shouldRejectRateLimitedUser() {
        RateLimiter strictLimiter = new RateLimiter(1);
        MessageRouter strictRouter = new MessageRouter(
                strictLimiter, false, Set.of());
        MessageDTO msg = MessageDTO.builder()
                .messageId("m4").senderId("spammer")
                .content("msg").timestamp(Instant.now()).build();

        strictRouter.shouldProcess(msg);
        assertThat(strictRouter.shouldProcess(msg)).isFalse();
    }

    @Test
    void shouldAcceptAllWhenWhitelistEmpty() {
        MessageRouter routerWithEmptyWhitelist = new MessageRouter(
                new RateLimiter(5), true, Set.of());
        MessageDTO msg = MessageDTO.builder()
                .messageId("m5").senderId("any-user")
                .content("hi").timestamp(Instant.now()).build();
        assertThat(routerWithEmptyWhitelist.shouldProcess(msg)).isTrue();
    }
}
