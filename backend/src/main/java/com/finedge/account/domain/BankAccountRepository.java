package com.finedge.account.domain;

import com.finedge.account.api.AccountDirectory.AccountRef;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface BankAccountRepository extends JpaRepository<BankAccount, UUID> {

    record AccountBalance(UUID id, BigDecimal balance) {
    }

    List<BankAccount> findByCustomerIdOrderByCreatedAt(UUID customerId);

    boolean existsByIdAndStatus(UUID id, AccountStatus status);

    boolean existsByCustomerIdAndAccountType(UUID customerId, AccountType accountType);

    /**
     * SELECT ... ORDER BY id FOR UPDATE. The fixed order prevents deadlock: with A→B and B→A at the same
     * time, both want the same row first, so one waits instead of each holding what the other needs.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from BankAccount a where a.id in :ids order by a.id")
    List<BankAccount> lockAll(Collection<UUID> ids);

    /*
     * The queries below return plain records, not entities. An entity read before the lock would stay in
     * Hibernate's memory with its old balance.
     */
    @Query("""
            select new com.finedge.account.api.AccountDirectory$AccountRef(a.id, a.accountNumber, a.customerId)
            from BankAccount a where a.id = :id and a.customerId is not null""")
    Optional<AccountRef> findRef(UUID id);

    @Query("""
            select new com.finedge.account.api.AccountDirectory$AccountRef(a.id, a.accountNumber, a.customerId)
            from BankAccount a where a.accountNumber = :accountNumber and a.customerId is not null""")
    Optional<AccountRef> findRefByNumber(String accountNumber);

    @Query("""
            select new com.finedge.account.api.AccountDirectory$AccountRef(a.id, a.accountNumber, a.customerId)
            from BankAccount a where a.id in :ids""")
    List<AccountRef> findRefs(Collection<UUID> ids);

    @Query("""
            select new com.finedge.account.api.AccountDirectory$AccountRef(a.id, a.accountNumber, a.customerId)
            from BankAccount a where a.accountType = :type order by a.accountNumber""")
    List<AccountRef> findRefsByType(AccountType type);

    @Query("select new com.finedge.account.domain.BankAccountRepository$AccountBalance(a.id, a.balance) from BankAccount a")
    List<AccountBalance> findBalances();

    @Query(value = "select nextval('account_number_seq')", nativeQuery = true)
    long nextAccountSequence();
}
