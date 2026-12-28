package com.finedge.payment.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Money expected through Razorpay, for an account or for one loan instalment. PENDING until Razorpay says that the customer paid, then PAID for good. */
@Entity
@Table(name = "payment_orders")
public class PaymentOrder {

    /** Chosen before saving, because Razorpay stores it as the receipt number of its own order. */
    @Id
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID customerId;

    @Column(nullable = false, updatable = false)
    private UUID accountId;

    @Column(nullable = false, updatable = false)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PaymentStatus status;

    @Column(nullable = false, updatable = false)
    private String razorpayOrderId;

    /** Both null when the customer adds money to an account. */
    @Column(updatable = false)
    private UUID loanId;

    @Column(updatable = false)
    private Integer instalmentNumber;

    private String razorpayPaymentId;

    @Enumerated(EnumType.STRING)
    private PaymentOutcome outcome;

    private UUID transactionId;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    private Instant paidAt;

    /** Null until saved, which tells Spring Data that this row is new although it already has an id. */
    @Version
    private Long version;

    protected PaymentOrder() {
    }

    public PaymentOrder(UUID id, UUID customerId, UUID accountId, BigDecimal amount, String razorpayOrderId,
                        Instant createdAt) {
        this.id = id;
        this.customerId = customerId;
        this.accountId = accountId;
        this.amount = amount;
        this.razorpayOrderId = razorpayOrderId;
        this.createdAt = createdAt;
        this.status = PaymentStatus.PENDING;
    }

    public static PaymentOrder forInstalment(UUID id, UUID customerId, UUID accountId, UUID loanId,
                                             int instalmentNumber, BigDecimal amount, String razorpayOrderId,
                                             Instant createdAt) {
        PaymentOrder order = new PaymentOrder(id, customerId, accountId, amount, razorpayOrderId, createdAt);
        order.loanId = loanId;
        order.instalmentNumber = instalmentNumber;
        return order;
    }

    public void markPaid(String paymentId, UUID transactionId, PaymentOutcome outcome, Instant now) {
        if (isPaid()) {
            throw new IllegalStateException("Payment order " + id + " is already paid");
        }
        this.status = PaymentStatus.PAID;
        this.razorpayPaymentId = paymentId;
        this.transactionId = transactionId;
        this.outcome = outcome;
        this.paidAt = now;
    }

    public boolean isPaid() {
        return status == PaymentStatus.PAID;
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

    public BigDecimal getAmount() {
        return amount;
    }

    public PaymentStatus getStatus() {
        return status;
    }

    public String getRazorpayOrderId() {
        return razorpayOrderId;
    }

    public boolean isForInstalment() {
        return loanId != null;
    }

    public UUID getLoanId() {
        return loanId;
    }

    public Integer getInstalmentNumber() {
        return instalmentNumber;
    }

    public PaymentOutcome getOutcome() {
        return outcome;
    }

    public UUID getTransactionId() {
        return transactionId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getPaidAt() {
        return paidAt;
    }
}
