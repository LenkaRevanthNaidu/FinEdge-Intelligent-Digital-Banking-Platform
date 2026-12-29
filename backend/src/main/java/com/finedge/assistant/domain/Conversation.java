package com.finedge.assistant.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "chatbot_conversations")
public class Conversation {

    private static final int MAX_TITLE_LENGTH = 80;

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID userId;

    @Column(nullable = false, updatable = false)
    private String title;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    protected Conversation() {
    }

    public Conversation(UUID userId, String firstQuestion, Instant now) {
        this.userId = userId;
        this.title = firstQuestion.length() <= MAX_TITLE_LENGTH ? firstQuestion
                : firstQuestion.substring(0, MAX_TITLE_LENGTH - 1) + "…";
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void touch(Instant now) {
        updatedAt = now;
    }

    public UUID getId() {
        return id;
    }

    public String getTitle() {
        return title;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
