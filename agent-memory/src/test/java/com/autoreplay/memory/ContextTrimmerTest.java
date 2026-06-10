package com.autoreplay.memory;

import com.autoreplay.memory.entity.Message;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ContextTrimmerTest {

    private ContextTrimmer trimmer;

    @BeforeEach
    void setUp() {
        trimmer = new ContextTrimmer(4000);
    }

    @Test
    void shouldReturnAllMessagesWhenUnderBudget() {
        List<Message> messages = createMessages(5, 10);
        List<Message> trimmed = trimmer.trim(messages);
        assertThat(trimmed).hasSize(5);
    }

    @Test
    void shouldKeepMostRecentWhenOverBudget() {
        List<Message> messages = createMessages(100, 200);
        List<Message> trimmed = trimmer.trim(messages);
        assertThat(trimmed.size()).isLessThan(messages.size());
        assertThat(trimmed.get(trimmed.size() - 1).getContent())
                .isEqualTo(messages.get(messages.size() - 1).getContent());
    }

    @Test
    void shouldHandleEmptyList() {
        List<Message> result = trimmer.trim(List.of());
        assertThat(result).isEmpty();
    }

    @Test
    void shouldKeepFirstIfOnlyOneMessage() {
        List<Message> messages = createMessages(1, 10000);
        List<Message> trimmed = trimmer.trim(messages);
        assertThat(trimmed).hasSize(1);
    }

    private List<Message> createMessages(int count, int contentLength) {
        List<Message> msgs = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            msgs.add(Message.builder()
                    .sessionId("test")
                    .role("user")
                    .content("A".repeat(contentLength))
                    .createdAt(Instant.now().plusSeconds(i))
                    .build());
        }
        return msgs;
    }
}
