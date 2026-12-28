package com.finedge.dayend.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Interest that one account earned on one day. The rate and balance are kept, so every payment can be explained. */
@Entity
@Table(name = "interest_accruals")
public class InterestAccrual {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private UUID accountId;

    @Column(nullable = false, updatable = false)
    private LocalDate businessDate;

    @Column(nullable = false, updatable = false)
    private BigDecimal closingBalance;

    @Column(nullable = false, updatable = false)
    private BigDecimal annualRate;

    @Column(nullable = false, updatable = false)
    private BigDecimal amount;

    /** The payment to the customer. Null until then. */
    private UUID transactionId;

    protected InterestAccrual() {
    }

    public InterestAccrual(UUID accountId, LocalDate businessDate, BigDecimal closingBalance, BigDecimal annualRate) {
        this.accountId = accountId;
        this.businessDate = businessDate;
        this.closingBalance = closingBalance;
        this.annualRate = annualRate;
        this.amount = InterestCalculator.forOneDay(closingBalance, annualRate);
    }
}
