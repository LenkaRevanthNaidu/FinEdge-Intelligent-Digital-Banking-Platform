package com.finedge.transaction.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** A one-time code for exactly one transfer. */
@Entity
@Table(name = "transfer_otps")
public class TransferOtp {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID userId;

    @Column(nullable = false, updatable = false)
    private String idempotencyKey;

    @Column(nullable = false, updatable = false)
    private UUID fromAccountId;

    @Column(nullable = false, updatable = false)
    private UUID toAccountId;

    @Column(nullable = false, updatable = false)
    private BigDecimal amount;

    /** Empty while the code waits for its mail. */
    private String codeHash;

    @Column(nullable = false)
    private int failedAttempts;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false, updatable = false)
    private Instant expiresAt;

    private Instant usedAt;

    protected TransferOtp() {
    }

    public TransferOtp(UUID userId, String idempotencyKey, UUID fromAccountId, UUID toAccountId, BigDecimal amount,
                       String codeHash, Instant createdAt, Instant expiresAt) {
        this.userId = userId;
        this.idempotencyKey = idempotencyKey;
        this.fromAccountId = fromAccountId;
        this.toAccountId = toAccountId;
        this.amount = amount;
        this.codeHash = codeHash;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
    }

    public boolean isUsable(Instant now, int maxAttempts) {
        return codeHash != null && usedAt == null && failedAttempts < maxAttempts && now.isBefore(expiresAt);
    }

    public boolean isWaitingForItsMail(Instant now) {
        return codeHash == null && now.isBefore(expiresAt);
    }

    public void setCodeHash(String newCodeHash) {
        this.codeHash = newCodeHash;
    }

    public boolean isFor(UUID from, UUID to, BigDecimal transferAmount) {
        return fromAccountId.equals(from) && toAccountId.equals(to) && amount.compareTo(transferAmount) == 0;
    }

    public void addFailedAttempt() {
        failedAttempts++;
    }

    public void markUsed(Instant now) {
        usedAt = now;
    }

    public UUID getId() {
        return id;
    }

    public String getCodeHash() {
        return codeHash;
    }

    public int getFailedAttempts() {
        return failedAttempts;
    }
}
