package com.autoreplay.adapter.dingtalk;

import com.autoreplay.core.dto.MessageDTO;
import com.autoreplay.core.event.MessageReceivedEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.ResponseEntity;

import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class DingTalkControllerTest {

    private DingTalkController controller;
    private DingTalkAdapter adapter;
    private ApplicationEventPublisher eventPublisher;

    @BeforeEach
    void setUp() {
        adapter = mock(DingTalkAdapter.class);
        eventPublisher = mock(ApplicationEventPublisher.class);
        controller = new DingTalkController(adapter, eventPublisher);
    }

    @Test
    void shouldReturn200OnValidSignature() {
        when(adapter.verifySignature(any(), any(), any())).thenReturn(true);
        when(adapter.parse(any())).thenReturn(MessageDTO.builder()
                .messageId("m1").senderId("u1").content("hello")
                .timestamp(Instant.now()).build());

        ResponseEntity<Map<String, Object>> response = controller.handleWebhook(
                "valid-sig", "1234567890",
                "{\"msgId\":\"m1\",\"senderId\":\"u1\",\"text\":{\"content\":\"hello\"}}");

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getBody().get("status")).isEqualTo("received");
        verify(eventPublisher).publishEvent(any(MessageReceivedEvent.class));
    }

    @Test
    void shouldReturn403OnInvalidSignature() {
        when(adapter.verifySignature(any(), any(), any())).thenReturn(false);

        ResponseEntity<Map<String, Object>> response = controller.handleWebhook(
                "bad-sig", "1234567890", "{}");

        assertThat(response.getStatusCode().value()).isEqualTo(403);
        assertThat(response.getBody().get("error")).isEqualTo("invalid signature");
        verify(eventPublisher, never()).publishEvent(any());
    }
}
