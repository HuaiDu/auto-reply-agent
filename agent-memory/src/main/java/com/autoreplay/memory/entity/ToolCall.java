package com.autoreplay.memory.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

@Entity
@Table(name = "tool_calls")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ToolCall {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(nullable = false)
    private String messageId;

    @Column(nullable = false, length = 100)
    private String toolName;

    @Column(columnDefinition = "JSONB")
    private String params;

    @Column(columnDefinition = "JSONB")
    private String result;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private CallStatus status;

    @Column(nullable = false)
    private Long durationMs;

    @Column(nullable = false)
    private Instant createdAt;

    public enum CallStatus {
        SUCCESS, FAILED, TIMEOUT
    }

    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
    }
}
