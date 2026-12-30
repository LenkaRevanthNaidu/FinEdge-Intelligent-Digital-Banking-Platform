package com.finedge.auth.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** A request to prove that an email address belongs to the user. The code is made when the mail is sent. */
@Entity
@Table(name = "email_confirmations")
public class EmailConfirmation {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID userId;

    @Column(nullable = false, updatable = false)
    private Instant requestedAt;

    private String codeHash;

    private Instant expiresAt;

    @Enumerated(EnumType.STRING)
    private EmailChannel channel;

    @Column(nullable = false)
    private int failedAttempts;

    protected EmailConfirmation() {
    }

    public EmailConfirmation(UUID userId, Instant requestedAt) {
        this.userId = userId;
        this.requestedAt = requestedAt;
    }

    public void setCode(String newCodeHash, Instant newExpiresAt, EmailChannel newChannel) {
        this.channel = newChannel;
        this.codeHash = newCodeHash;
        this.expiresAt = newExpiresAt;
    }

    public boolean isUsable(Instant now, int maxAttempts) {
        return codeHash != null && failedAttempts < maxAttempts && now.isBefore(expiresAt);
    }

    public void addFailedAttempt() {
        failedAttempts++;
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public Instant getRequestedAt() {
        return requestedAt;
    }

    public EmailChannel getChannel() {
        return channel;
    }

    public String getCodeHash() {
        return codeHash;
    }

    public int getFailedAttempts() {
        return failedAttempts;
    }
}
