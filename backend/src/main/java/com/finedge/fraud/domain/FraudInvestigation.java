package com.finedge.fraud.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Who looked into an alert and what they concluded. Changed only through FraudAlert. */
@Entity
@Table(name = "fraud_investigations")
public class FraudInvestigation {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "alert_id", updatable = false)
    private FraudAlert alert;

    @Column(nullable = false, updatable = false)
    private UUID analystId;

    /** True if this investigation froze the account, so only then may closing it unfreeze the account. */
    @Column(nullable = false)
    private boolean frozeAccount;

    private String notes;

    @Column(nullable = false, updatable = false)
    private Instant startedAt;

    private Instant closedAt;

    protected FraudInvestigation() {
    }

    FraudInvestigation(FraudAlert alert, UUID analystId, Instant startedAt) {
        this.alert = alert;
        this.analystId = analystId;
        this.startedAt = startedAt;
    }

    void recordFreeze() {
        this.frozeAccount = true;
    }

    void close(String conclusion, Instant now) {
        this.notes = conclusion;
        this.closedAt = now;
    }

    public UUID getAnalystId() {
        return analystId;
    }

    public boolean isFrozeAccount() {
        return frozeAccount;
    }

    public String getNotes() {
        return notes;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getClosedAt() {
        return closedAt;
    }
}
