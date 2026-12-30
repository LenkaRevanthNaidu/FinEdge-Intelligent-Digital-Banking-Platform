package com.finedge.auth.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** A request for a link that lets the user choose a new password, once. */
@Entity
@Table(name = "password_resets")
public class PasswordReset {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID userId;

    @Column(nullable = false, updatable = false)
    private Instant requestedAt;

    private String tokenHash;

    private Instant expiresAt;

    private Instant usedAt;

    protected PasswordReset() {
    }

    public PasswordReset(UUID userId, Instant requestedAt) {
        this.userId = userId;
        this.requestedAt = requestedAt;
    }

    public void setToken(String newTokenHash, Instant newExpiresAt) {
        this.tokenHash = newTokenHash;
        this.expiresAt = newExpiresAt;
    }

    public boolean isUsable(Instant now) {
        return usedAt == null && expiresAt != null && now.isBefore(expiresAt);
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public Instant getUsedAt() {
        return usedAt;
    }
}
