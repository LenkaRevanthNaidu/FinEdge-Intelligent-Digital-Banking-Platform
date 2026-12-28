package com.finedge.fraud.domain;

import com.finedge.common.error.ApiException;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.http.HttpStatus;

/** A transfer that looks suspicious. OPEN, then INVESTIGATING by one analyst, then one of two results. */
@Entity
@Table(name = "fraud_alerts")
public class FraudAlert {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID transactionId;

    @Column(nullable = false, updatable = false)
    private UUID accountId;

    @Column(nullable = false, updatable = false)
    private UUID customerId;

    @Column(nullable = false, updatable = false)
    private BigDecimal amount;

    @Column(nullable = false, updatable = false)
    private int riskScore;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private FraudSeverity severity;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, updatable = false)
    private List<FraudRule> reasons;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private FraudAlertStatus status;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @OneToOne(mappedBy = "alert", cascade = CascadeType.PERSIST)
    private FraudInvestigation investigation;

    /** If two analysts take the alert at the same moment, the second save fails with a 409. */
    @Version
    private long version;

    protected FraudAlert() {
    }

    public FraudAlert(UUID transactionId, UUID accountId, UUID customerId, BigDecimal amount, int riskScore,
                      FraudSeverity severity, List<FraudRule> reasons, Instant createdAt) {
        this.transactionId = transactionId;
        this.accountId = accountId;
        this.customerId = customerId;
        this.amount = amount;
        this.riskScore = riskScore;
        this.severity = severity;
        this.reasons = List.copyOf(reasons);
        this.createdAt = createdAt;
        this.status = FraudAlertStatus.OPEN;
    }

    public void startInvestigation(UUID analystId, Instant now) {
        if (status != FraudAlertStatus.OPEN) {
            throw new ApiException(HttpStatus.CONFLICT, "ALERT_ALREADY_TAKEN",
                    "This alert is already being investigated or closed.");
        }
        this.status = FraudAlertStatus.INVESTIGATING;
        this.investigation = new FraudInvestigation(this, analystId, now);
    }

    public void recordFreeze() {
        investigation.recordFreeze();
    }

    public void close(boolean fraud, String notes, Instant now) {
        this.status = fraud ? FraudAlertStatus.CONFIRMED_FRAUD : FraudAlertStatus.FALSE_POSITIVE;
        investigation.close(notes, now);
    }

    /** Only the analyst who took the alert may act on it, and only until it is closed. */
    public void requireInvestigatedBy(UUID analystId) {
        if (status != FraudAlertStatus.INVESTIGATING || !investigation.getAnalystId().equals(analystId)) {
            throw new ApiException(HttpStatus.CONFLICT, "NOT_YOUR_INVESTIGATION",
                    "Start the investigation first. Only its analyst can act on it, until it is closed.");
        }
    }

    /** Money is returned only after the decision, and by the analyst who made it. */
    public void requireConfirmedBy(UUID analystId) {
        if (status != FraudAlertStatus.CONFIRMED_FRAUD) {
            throw new ApiException(HttpStatus.CONFLICT, "FRAUD_NOT_CONFIRMED", "Confirm the fraud first.");
        }
        if (!investigation.getAnalystId().equals(analystId)) {
            throw new ApiException(HttpStatus.CONFLICT, "NOT_YOUR_INVESTIGATION",
                    "Only the analyst who confirmed this fraud can return the money.");
        }
    }

    public UUID getId() {
        return id;
    }

    public UUID getTransactionId() {
        return transactionId;
    }

    public UUID getAccountId() {
        return accountId;
    }

    public UUID getCustomerId() {
        return customerId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public int getRiskScore() {
        return riskScore;
    }

    public FraudSeverity getSeverity() {
        return severity;
    }

    public List<FraudRule> getReasons() {
        return reasons;
    }

    public FraudAlertStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public FraudInvestigation getInvestigation() {
        return investigation;
    }
}
