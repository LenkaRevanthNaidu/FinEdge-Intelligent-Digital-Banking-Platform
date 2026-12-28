package com.finedge.loan.domain;

import com.finedge.loan.domain.EmiCalculator.Instalment;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** One line of the repayment schedule. The whole schedule is saved when the loan is approved. */
@Entity
@Table(name = "loan_repayments")
public class LoanRepayment {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "loan_id", updatable = false)
    private LoanApplication loan;

    @Column(nullable = false, updatable = false)
    private int instalmentNumber;

    @Column(nullable = false, updatable = false)
    private LocalDate dueDate;

    @Column(nullable = false, updatable = false)
    private BigDecimal principal;

    @Column(nullable = false, updatable = false)
    private BigDecimal interest;

    @Column(nullable = false, updatable = false)
    private BigDecimal amount;

    @Column(nullable = false, updatable = false)
    private BigDecimal balanceAfter;

    private Instant paidAt;

    /** The first day after the due date. Set by the day-end job, and kept after a late payment. */
    private LocalDate overdueSince;

    @Column(nullable = false)
    private BigDecimal lateFee = BigDecimal.ZERO.setScale(2);

    private UUID transactionId;

    protected LoanRepayment() {
    }

    LoanRepayment(LoanApplication loan, Instalment instalment) {
        this.loan = loan;
        this.instalmentNumber = instalment.number();
        this.dueDate = instalment.dueDate();
        this.principal = instalment.principal();
        this.interest = instalment.interest();
        this.amount = instalment.amount();
        this.balanceAfter = instalment.balanceAfter();
    }

    void markPaid(UUID paidWithTransaction, Instant now) {
        this.transactionId = paidWithTransaction;
        this.paidAt = now;
    }

    void markOverdue() {
        this.overdueSince = dueDate.plusDays(1);
    }

    /** Once per instalment and never on an earlier fee, so a debt cannot grow by itself. */
    void chargeLateFee(BigDecimal fee) {
        this.lateFee = fee;
    }

    public boolean isLate() {
        return overdueSince != null;
    }

    public boolean hasLateFee() {
        return lateFee.signum() > 0;
    }

    public BigDecimal amountDue() {
        return amount.add(lateFee);
    }

    public boolean isPaid() {
        return paidAt != null;
    }

    public int getInstalmentNumber() {
        return instalmentNumber;
    }

    public LocalDate getDueDate() {
        return dueDate;
    }

    public BigDecimal getPrincipal() {
        return principal;
    }

    public BigDecimal getInterest() {
        return interest;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public BigDecimal getBalanceAfter() {
        return balanceAfter;
    }

    public BigDecimal getLateFee() {
        return lateFee;
    }

    public Instant getPaidAt() {
        return paidAt;
    }
}
