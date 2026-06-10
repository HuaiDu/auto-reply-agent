package com.autoreplay.memory.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

@Entity
@Table(name = "users")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(nullable = false, unique = true)
    private String dingtalkId;

    @Column(length = 100)
    private String userName;

    @Column(length = 100)
    private String department;

    @Column(length = 50)
    private String role;

    @Column(columnDefinition = "JSONB")
    private String preferences;

    @Column(nullable = false)
    private Instant createdAt;

    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
    }
}
