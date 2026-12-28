package com.finedge.transaction.domain;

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
import org.hibernate.annotations.Immutable;

/** One business event, such as a transfer. Its ledger entries say which accounts changed and by how much. */
@Entity
@Immutable
@Table(name = "transactions")
public class BankTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TransactionType type;

    @Column(nullable = false)
    private UUID initiatedBy;

    @Column(nullable = false)
    private String idempotencyKey;

    private String description;

    /** Only for a REVERSAL: the transfer whose money it returns. The transfer itself never changes. */
    private UUID reversesTransactionId;

    @Column(nullable = false)
    private Instant createdAt;

    protected BankTransaction() {
    }

    public BankTransaction(TransactionType type, UUID initiatedBy, String idempotencyKey, String description,
                           UUID reversesTransactionId, Instant createdAt) {
        this.type = type;
        this.initiatedBy = initiatedBy;
        this.idempotencyKey = idempotencyKey;
        this.description = description;
        this.reversesTransactionId = reversesTransactionId;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public TransactionType getType() {
        return type;
    }

    public String getDescription() {
        return description;
    }

    public UUID getReversesTransactionId() {
        return reversesTransactionId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
