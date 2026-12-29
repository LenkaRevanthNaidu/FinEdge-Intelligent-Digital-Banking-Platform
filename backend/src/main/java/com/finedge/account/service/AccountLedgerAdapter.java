package com.finedge.account.service;

import com.finedge.account.api.AccountDirectory;
import com.finedge.account.api.AccountPostings;
import com.finedge.account.domain.AccountStatus;
import com.finedge.account.domain.AccountType;
import com.finedge.account.domain.BankAccount;
import com.finedge.account.domain.BankAccountRepository;
import com.finedge.account.domain.BankAccountRepository.AccountBalance;
import com.finedge.customer.api.CustomerDirectory;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** What this module offers to others. The transaction module never sees the BankAccount entity. */
@Service
class AccountLedgerAdapter implements AccountDirectory, AccountPostings {

    private final BankAccountRepository accounts;
    private final CustomerDirectory customers;
    private final AccountChanges changes;

    AccountLedgerAdapter(BankAccountRepository accounts, CustomerDirectory customers, AccountChanges changes) {
        this.accounts = accounts;
        this.customers = customers;
        this.changes = changes;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<AccountRef> findOwnedBy(UUID accountId, UUID customerId) {
        return accounts.findRef(accountId).filter(account -> account.customerId().equals(customerId));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<AccountRef> findByNumber(String accountNumber) {
        return accounts.findRefByNumber(accountNumber);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<AccountRef> findVisibleTo(UUID accountId, UUID userId) {
        return accounts.findRef(accountId).filter(account -> customers.findById(account.customerId())
                .filter(owner -> owner.isOwnedBy(userId) || owner.isAssignedTo(userId)).isPresent());
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isActive(UUID accountId) {
        return accounts.existsByIdAndStatus(accountId, AccountStatus.ACTIVE);
    }

    @Override
    @Transactional(readOnly = true)
    public List<AccountRef> savingsAccounts() {
        return accounts.findRefsByType(AccountType.SAVINGS);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<AccountRef> findById(UUID accountId) {
        return accounts.findRefs(List.of(accountId)).stream().findFirst();
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, String> accountNumbers(Collection<UUID> accountIds) {
        return accounts.findRefs(accountIds).stream()
                .collect(Collectors.toMap(AccountRef::id, AccountRef::accountNumber));
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void lock(Collection<UUID> accountIds) {
        Set<UUID> ids = Set.copyOf(accountIds);
        if (accounts.lockAll(ids).size() != ids.size()) {
            throw new IllegalStateException("An account to lock does not exist");
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean canDebit(UUID accountId, BigDecimal amount) {
        return locked(accountId).canDebit(amount);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void requireCanMove(UUID fromAccountId, UUID toAccountId, BigDecimal amount) {
        locked(fromAccountId).requireCanDebit(amount);
        locked(toAccountId).requireCanCredit();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public BigDecimal balance(UUID accountId) {
        return locked(accountId).getBalance();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public BigDecimal debit(UUID accountId, BigDecimal amount) {
        BankAccount account = locked(accountId);
        changes.announce(account);
        return account.debit(amount);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public BigDecimal credit(UUID accountId, BigDecimal amount) {
        BankAccount account = locked(accountId);
        changes.announce(account);
        return account.credit(amount);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public BigDecimal debitEvenIfFrozen(UUID accountId, BigDecimal amount) {
        BankAccount account = locked(accountId);
        changes.announce(account);
        return account.debitEvenIfFrozen(amount);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public BigDecimal creditEvenIfFrozen(UUID accountId, BigDecimal amount) {
        BankAccount account = locked(accountId);
        changes.announce(account);
        return account.creditEvenIfFrozen(amount);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, BigDecimal> storedBalances() {
        return accounts.findBalances().stream()
                .collect(Collectors.toMap(AccountBalance::id, AccountBalance::balance));
    }

    /** Already loaded by lock(), so Hibernate returns the same object without another query. */
    private BankAccount locked(UUID accountId) {
        return accounts.findById(accountId).orElseThrow();
    }
}
