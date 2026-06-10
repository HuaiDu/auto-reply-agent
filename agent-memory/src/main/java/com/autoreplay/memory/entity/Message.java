package com.autoreplay.memory.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

@Entity
@Table(name = "messages", indexes = {
        @Index(name = "idx_messages_session_id", columnList = "sessionId"),
        @Index(name = "idx_messages_created_at", columnList = "createdAt")
})
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Message {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(nullable = false)
    private String sessionId;

    /** user / agent / system */
    @Column(nullable = false, length = 20)
    private String role;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    /** intent 分类: FAQ / WORK_ORDER / APPROVAL / ESCALATE / CHITCHAT */
    @Column(length = 50)
    private String intentType;

    @Column(length = 50)
    private String toolCallId;

    @Column(columnDefinition = "JSONB")
    private String metadata;

    @Column(nullable = false)
    private Instant createdAt;

    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
    }
}
