package com.finedge.loan.domain;

import com.finedge.common.error.ApiException;
import com.finedge.loan.domain.EmiCalculator.Instalment;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;

/** A request for a loan and, once approved, the loan itself. */
@Entity
@Table(name = "loan_applications")
public class LoanApplication {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID customerId;

    @Column(nullable = false, updatable = false)
    private UUID accountId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private LoanType loanType;

    @Column(nullable = false, updatable = false)
    private BigDecimal amount;

    @Column(nullable = false, updatable = false)
    private int termMonths;

    @Column(nullable = false, updatable = false)
    private BigDecimal annualRate;

    @Column(nullable = false, updatable = false)
    private BigDecimal monthlyInstalment;

    @Column(nullable = false, updatable = false)
    private BigDecimal monthlyIncome;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private LoanStatus status;

    @Column(nullable = false, updatable = false)
    private Instant submittedAt;

    private UUID decidedBy;

    private Instant decidedAt;

    private String rejectionReason;

    private UUID disbursementTransactionId;

    @OneToMany(mappedBy = "loan", cascade = CascadeType.PERSIST)
    @OrderBy("instalmentNumber")
    private List<LoanRepayment> repayments = new ArrayList<>();

    /** Row locks do the real work. This catches code that forgets to take one. */
    @Version
    private long version;

    protected LoanApplication() {
    }

    public LoanApplication(UUID customerId, UUID accountId, LoanType loanType, BigDecimal amount, int termMonths,
                           BigDecimal annualRate, BigDecimal monthlyIncome, Instant submittedAt) {
        this.customerId = customerId;
        this.accountId = accountId;
        this.loanType = loanType;
        this.amount = amount;
        this.termMonths = termMonths;
        this.annualRate = annualRate;
        this.monthlyInstalment = EmiCalculator.instalment(amount, annualRate, termMonths);
        this.monthlyIncome = monthlyIncome;
        this.submittedAt = submittedAt;
        this.status = LoanStatus.PENDING;
    }

    public void approve(UUID officerId, List<Instalment> schedule, Instant now) {
        decide(LoanStatus.ACTIVE, officerId, now);
        schedule.forEach(instalment -> repayments.add(new LoanRepayment(this, instalment)));
    }

    public void recordPayOut(UUID transactionId) {
        this.disbursementTransactionId = transactionId;
    }

    public void reject(UUID officerId, String reason, Instant now) {
        decide(LoanStatus.REJECTED, officerId, now);
        this.rejectionReason = reason;
    }

    private void decide(LoanStatus decision, UUID officerId, Instant now) {
        if (status != LoanStatus.PENDING) {
            throw new ApiException(HttpStatus.CONFLICT, "LOAN_ALREADY_DECIDED",
                    "This application has already been decided.");
        }
        this.status = decision;
        this.decidedBy = officerId;
        this.decidedAt = now;
    }

    /** Instalments are paid in order, so there is never a gap in the schedule. */
    public LoanRepayment instalmentToPay(int number) {
        LoanRepayment wanted = repayments.stream().filter(line -> line.getInstalmentNumber() == number).findFirst()
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "INSTALMENT_NOT_FOUND",
                        "This loan has no such instalment."));
        boolean earlierUnpaid = repayments.stream()
                .anyMatch(line -> line.getInstalmentNumber() < number && !line.isPaid());
        if (earlierUnpaid) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "EARLIER_INSTALMENT_UNPAID",
                    "Pay the earlier instalments first.");
        }
        return wanted;
    }

    public void recordPayment(LoanRepayment instalment, UUID transactionId, Instant now) {
        instalment.markPaid(transactionId, now);
        if (repayments.stream().allMatch(LoanRepayment::isPaid)) {
            this.status = LoanStatus.CLOSED;
        }
    }

    /** Unpaid instalments that should have been paid by the end of this day, oldest first. */
    public List<LoanRepayment> unpaidDueBy(LocalDate day) {
        return repayments.stream().filter(line -> !line.isPaid() && !line.getDueDate().isAfter(day)).toList();
    }

    public void markOverdue(LoanRepayment instalment) {
        instalment.markOverdue();
    }

    public void chargeLateFee(LoanRepayment instalment, BigDecimal fee) {
        instalment.chargeLateFee(fee);
    }

    /** Principal the customer still owes. Zero before the money is paid out. */
    public BigDecimal outstandingPrincipal() {
        return repayments.stream().filter(line -> !line.isPaid()).map(LoanRepayment::getPrincipal)
                .reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
    }

    public UUID getId() {
        return id;
    }

    public UUID getCustomerId() {
        return customerId;
    }

    public UUID getAccountId() {
        return accountId;
    }

    public LoanType getLoanType() {
        return loanType;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public int getTermMonths() {
        return termMonths;
    }

    public BigDecimal getAnnualRate() {
        return annualRate;
    }

    public BigDecimal getMonthlyInstalment() {
        return monthlyInstalment;
    }

    public BigDecimal getMonthlyIncome() {
        return monthlyIncome;
    }

    public LoanStatus getStatus() {
        return status;
    }

    public Instant getSubmittedAt() {
        return submittedAt;
    }

    public Instant getDecidedAt() {
        return decidedAt;
    }

    public String getRejectionReason() {
        return rejectionReason;
    }

    public List<LoanRepayment> getRepayments() {
        return List.copyOf(repayments);
    }
}
