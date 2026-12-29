package com.finedge.account.domain;

import com.finedge.common.error.ApiException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.springframework.http.HttpStatus;

/** There is no setBalance: money moves only through debit and credit, which check the rules. */
@Entity
@Table(name = "bank_accounts")
public class BankAccount {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, updatable = false)
    private String accountNumber;

    @Column(updatable = false)
    private UUID customerId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private AccountType accountType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AccountStatus status;

    /** Kept next to the ledger for speed. Reconciliation proves that the two agree. */
    @Column(nullable = false)
    private BigDecimal balance;

    /** Row locks do the real work. This catches code that forgets to take one. */
    @Version
    private long version;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(nullable = false)
    private Instant updatedAt;

    protected BankAccount() {
    }

    public BankAccount(String accountNumber, UUID customerId, AccountType accountType) {
        this.accountNumber = accountNumber;
        this.customerId = customerId;
        this.accountType = accountType;
        this.status = AccountStatus.ACTIVE;
        this.balance = BigDecimal.ZERO.setScale(2);
    }

    public BigDecimal debit(BigDecimal amount) {
        requireNotFrozen();
        return debitEvenIfFrozen(amount);
    }

    /** A freeze stops the customer, not the bank returning stolen money. The balance rule stays. */
    public BigDecimal debitEvenIfFrozen(BigDecimal amount) {
        requirePositive(amount);
        requireCovers(amount);
        balance = balance.subtract(amount);
        return balance;
    }

    /** Throws what debit would throw, but takes nothing. */
    public void requireCanDebit(BigDecimal amount) {
        requireNotFrozen();
        requireCovers(amount);
    }

    private void requireNotFrozen() {
        if (status == AccountStatus.FROZEN) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "ACCOUNT_FROZEN",
                    "This account is frozen. Contact the bank.");
        }
    }

    private void requireCovers(BigDecimal amount) {
        if (!covers(amount)) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "INSUFFICIENT_FUNDS",
                    "The account balance is too low.");
        }
    }

    /** The same rules as debit, for a caller that wants an answer instead of an error. */
    public boolean canDebit(BigDecimal amount) {
        return status == AccountStatus.ACTIVE && covers(amount);
    }

    private boolean covers(BigDecimal amount) {
        // compareTo, never equals: equals treats 10.0 and 10.00 as different.
        return accountType == AccountType.INTERNAL || balance.compareTo(amount) >= 0;
    }

    public BigDecimal credit(BigDecimal amount) {
        requireCanCredit();
        return creditEvenIfFrozen(amount);
    }

    /** Throws what credit would throw, but adds nothing. */
    public void requireCanCredit() {
        if (status == AccountStatus.FROZEN) {
            // Does not say why, because the sender should not learn about another customer's account.
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "ACCOUNT_CANNOT_RECEIVE",
                    "The receiving account cannot accept money right now.");
        }
    }

    public BigDecimal creditEvenIfFrozen(BigDecimal amount) {
        requirePositive(amount);
        balance = balance.add(amount);
        return balance;
    }

    public void changeStatus(AccountStatus newStatus) {
        this.status = newStatus;
    }

    private static void requirePositive(BigDecimal amount) {
        if (amount.signum() <= 0) {
            throw new IllegalArgumentException("Amount must be positive");
        }
    }

    public UUID getId() {
        return id;
    }

    public String getAccountNumber() {
        return accountNumber;
    }

    public UUID getCustomerId() {
        return customerId;
    }

    public AccountType getAccountType() {
        return accountType;
    }

    public AccountStatus getStatus() {
        return status;
    }

    public BigDecimal getBalance() {
        return balance;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
