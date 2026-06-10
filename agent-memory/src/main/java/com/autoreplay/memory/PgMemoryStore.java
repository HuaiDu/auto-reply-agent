package com.autoreplay.memory;

import com.autoreplay.memory.entity.Message;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;

/**
 * PostgreSQL 长期记忆持久化。
 */
@Component
public class PgMemoryStore {

    private static final Logger log = LoggerFactory.getLogger(PgMemoryStore.class);

    private final MessageRepository messageRepository;

    public PgMemoryStore(MessageRepository messageRepository) {
        this.messageRepository = messageRepository;
    }

    public void save(Message message) {
        messageRepository.save(message);
        log.debug("Message persisted: session={}, role={}",
                message.getSessionId(), message.getRole());
    }

    public List<Message> getHistory(String sessionId, int limit) {
        List<Message> messages = messageRepository.findRecentBySessionId(sessionId, limit);
        Collections.reverse(messages);
        return messages;
    }
}
