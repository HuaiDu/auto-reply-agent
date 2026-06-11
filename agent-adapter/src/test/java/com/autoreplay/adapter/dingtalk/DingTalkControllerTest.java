package com.autoreplay.adapter.dingtalk;

import com.autoreplay.adapter.router.MessageRouter;
import com.autoreplay.adapter.router.RateLimiter;
import com.autoreplay.core.dto.MessageDTO;
import com.autoreplay.core.event.MessageReceivedEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.ResponseEntity;

import java.time.Instant;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class DingTalkControllerTest {

    private DingTalkController controller;
    private FakeDingTalkAdapter adapter;
    private FakeMessageRouter router;
    private CapturingEventPublisher eventPublisher;

    @BeforeEach
    void setUp() {
        adapter = new FakeDingTalkAdapter();
        router = new FakeMessageRouter();
        eventPublisher = new CapturingEventPublisher();
        controller = new DingTalkController(adapter, router, eventPublisher);
    }

    @Test
    void shouldReturn200OnValidSignature() {
        adapter.signatureValid = true;
        adapter.message = MessageDTO.builder()
                .messageId("m1").senderId("u1").content("hello")
                .timestamp(Instant.now()).build();

        ResponseEntity<Map<String, Object>> response = controller.handleWebhook(
                "valid-sig", "1234567890",
                "{\"msgId\":\"m1\",\"senderId\":\"u1\",\"text\":{\"content\":\"hello\"}}");

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getBody().get("status")).isEqualTo("received");
        assertThat(eventPublisher.publishedEvent).isInstanceOf(MessageReceivedEvent.class);
    }

    @Test
    void shouldReturn403OnInvalidSignature() {
        adapter.signatureValid = false;

        ResponseEntity<Map<String, Object>> response = controller.handleWebhook(
                "bad-sig", "1234567890", "{}");

        assertThat(response.getStatusCode().value()).isEqualTo(403);
        assertThat(response.getBody().get("error")).isEqualTo("invalid signature");
        assertThat(eventPublisher.publishedEvent).isNull();
    }

    @Test
    void shouldFilterRejectedMessage() {
        adapter.signatureValid = true;
        adapter.message = MessageDTO.builder()
                .messageId("m2").senderId("spammer").content("spam")
                .timestamp(Instant.now()).build();
        router.shouldProcess = false;

        ResponseEntity<Map<String, Object>> response = controller.handleWebhook(
                "valid-sig", "1234567890",
                "{\"msgId\":\"m2\",\"senderId\":\"spammer\",\"text\":{\"content\":\"spam\"}}");

        assertThat(response.getBody().get("status")).isEqualTo("filtered");
        assertThat(eventPublisher.publishedEvent).isNull();
    }

    private static class FakeDingTalkAdapter extends DingTalkAdapter {
        private boolean signatureValid = true;
        private MessageDTO message = MessageDTO.builder()
                .messageId("m1")
                .senderId("u1")
                .content("hello")
                .timestamp(Instant.now())
                .build();

        FakeDingTalkAdapter() {
            super("test-key", "test-secret", "test-token", null);
        }

        @Override
        public boolean verifySignature(String payload, String signature, String timestamp) {
            return signatureValid;
        }

        @Override
        public MessageDTO parse(String rawPayload) {
            return message;
        }
    }

    private static class FakeMessageRouter extends MessageRouter {
        private boolean shouldProcess = true;

        FakeMessageRouter() {
            super(new RateLimiter(30), false, Set.of());
        }

        @Override
        public boolean shouldProcess(MessageDTO msg) {
            return shouldProcess;
        }
    }

    private static class CapturingEventPublisher implements ApplicationEventPublisher {
        private Object publishedEvent;

        @Override
        public void publishEvent(Object event) {
            this.publishedEvent = event;
        }
    }
}
