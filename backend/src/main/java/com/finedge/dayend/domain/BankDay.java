package com.finedge.dayend.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.data.domain.Persistable;

/** A finished day and what the job did on it. Saved last, so an interrupted day is simply done again. */
@Entity
@Table(name = "bank_days")
public class BankDay implements Persistable<LocalDate> {

    /** interestAccrued has parts of a paisa. Here it is only shown, so it is rounded. */
    public record Totals(BigDecimal interestAccrued, BigDecimal interestPaid, int instalmentsCollected,
                         BigDecimal amountCollected, int instalmentsOverdue, BigDecimal lateFeesCharged,
                         int failures) {
    }

    @Id
    private LocalDate businessDate;

    @Column(nullable = false, updatable = false)
    private Instant closedAt;

    @Column(updatable = false)
    private UUID closedBy;

    @Column(nullable = false, updatable = false)
    private BigDecimal interestAccrued;

    @Column(nullable = false, updatable = false)
    private BigDecimal interestPaid;

    @Column(nullable = false, updatable = false)
    private int instalmentsCollected;

    @Column(nullable = false, updatable = false)
    private BigDecimal amountCollected;

    @Column(nullable = false, updatable = false)
    private int instalmentsOverdue;

    @Column(nullable = false, updatable = false)
    private BigDecimal lateFeesCharged;

    @Column(nullable = false, updatable = false)
    private int failures;

    @Transient
    private boolean isNew = true;

    protected BankDay() {
    }

    public BankDay(LocalDate businessDate, Instant closedAt, UUID closedBy, Totals totals) {
        this.businessDate = businessDate;
        this.closedAt = closedAt;
        this.closedBy = closedBy;
        this.interestAccrued = totals.interestAccrued().setScale(2, RoundingMode.HALF_UP);
        this.interestPaid = totals.interestPaid();
        this.instalmentsCollected = totals.instalmentsCollected();
        this.amountCollected = totals.amountCollected();
        this.instalmentsOverdue = totals.instalmentsOverdue();
        this.lateFeesCharged = totals.lateFeesCharged();
        this.failures = totals.failures();
    }

    @Override
    public LocalDate getId() {
        return businessDate;
    }

    /** We choose the id ourselves. Without this, save() would try to update a row instead of adding one. */
    @Override
    public boolean isNew() {
        return isNew;
    }

    @PostLoad
    @PostPersist
    void saved() {
        this.isNew = false;
    }

    public Instant getClosedAt() {
        return closedAt;
    }

    public UUID getClosedBy() {
        return closedBy;
    }

    public BigDecimal getInterestAccrued() {
        return interestAccrued;
    }

    public BigDecimal getInterestPaid() {
        return interestPaid;
    }

    public int getInstalmentsCollected() {
        return instalmentsCollected;
    }

    public BigDecimal getAmountCollected() {
        return amountCollected;
    }

    public int getInstalmentsOverdue() {
        return instalmentsOverdue;
    }

    public BigDecimal getLateFeesCharged() {
        return lateFeesCharged;
    }

    public int getFailures() {
        return failures;
    }
}
