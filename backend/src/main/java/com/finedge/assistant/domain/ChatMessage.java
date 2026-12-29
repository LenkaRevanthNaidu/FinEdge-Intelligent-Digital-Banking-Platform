package com.finedge.assistant.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** One question and its answer. */
@Entity
@Table(name = "chatbot_messages")
public class ChatMessage {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID conversationId;

    @Column(nullable = false, updatable = false)
    private String question;

    @Column(nullable = false, updatable = false)
    private String answer;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private AnswerKind kind;

    /** Saved as a JSON array in one column. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, updatable = false)
    private List<Source> sources;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    protected ChatMessage() {
    }

    public ChatMessage(UUID conversationId, String question, String answer, AnswerKind kind, List<Source> sources,
                       Instant createdAt) {
        this.conversationId = conversationId;
        this.question = question;
        this.answer = answer;
        this.kind = kind;
        this.sources = sources;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getConversationId() {
        return conversationId;
    }

    public String getQuestion() {
        return question;
    }

    public String getAnswer() {
        return answer;
    }

    public AnswerKind getKind() {
        return kind;
    }

    public List<Source> getSources() {
        return sources;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
