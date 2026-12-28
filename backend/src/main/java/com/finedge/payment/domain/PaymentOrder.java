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

/** One attempt to add money. PENDING until Razorpay says that the customer paid, then PAID for good. */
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

    private String razorpayPaymentId;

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

    public void markPaid(String paymentId, UUID transactionId, Instant now) {
        if (isPaid()) {
            throw new IllegalStateException("Payment order " + id + " is already paid");
        }
        this.status = PaymentStatus.PAID;
        this.razorpayPaymentId = paymentId;
        this.transactionId = transactionId;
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
