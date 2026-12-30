package com.finedge.transaction.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/** No delete method: the ledger is append-only. */
public interface LedgerEntryRepository extends Repository<LedgerEntry, Long> {

    record AccountTotal(UUID accountId, BigDecimal balance) {
    }

    record ReturnedTotal(UUID transferId, BigDecimal amount) {
    }

    LedgerEntry save(LedgerEntry entry);

    List<LedgerEntry> findByTransactionIdOrderById(UUID transactionId);

    List<LedgerEntry> findByTransactionIdIn(Collection<UUID> transactionIds);

    /** Newest first by id, because two entries can share a timestamp but never an id. */
    @EntityGraph(attributePaths = "transaction")
    Page<LedgerEntry> findByAccountIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByIdDesc(
            UUID accountId, Instant from, Instant before, Pageable pageable);

    /** Oldest first, the order of a printed statement. */
    @EntityGraph(attributePaths = "transaction")
    List<LedgerEntry> findByAccountIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderById(
            UUID accountId, Instant from, Instant before, Limit limit);

    /** Null when nothing was sent, as SQL's sum does. */
    @Query("""
            select sum(e.amount) from LedgerEntry e
            where e.accountId = :accountId and e.direction = EntryDirection.DEBIT
              and e.transaction.type = TransactionType.TRANSFER and e.createdAt >= :since""")
    BigDecimal sumTransfersOut(UUID accountId, Instant since);

    @Query("""
            select count(e) from LedgerEntry e
            where e.accountId = :accountId and e.direction = EntryDirection.DEBIT
              and e.transaction.type = TransactionType.TRANSFER and e.createdAt > :after and e.createdAt <= :until""")
    long countTransfersOut(UUID accountId, Instant after, Instant until);

    /** How much of each transfer went back so far. Transfers without a reversal are left out. */
    @Query("""
            select new com.finedge.transaction.domain.LedgerEntryRepository$ReturnedTotal(
                e.transaction.reversesTransactionId, sum(e.amount))
            from LedgerEntry e
            where e.transaction.reversesTransactionId in :transferIds and e.direction = EntryDirection.CREDIT
            group by e.transaction.reversesTransactionId""")
    List<ReturnedTotal> sumReturned(Collection<UUID> transferIds);

    @Query("""
            select new com.finedge.transaction.domain.LedgerEntryRepository$AccountTotal(e.accountId,
                sum(case when e.direction = EntryDirection.CREDIT then e.amount else -e.amount end))
            from LedgerEntry e group by e.accountId""")
    List<AccountTotal> sumByAccount();

    /** The newest entry of each account before that moment already holds the balance. */
    @Query("""
            select new com.finedge.transaction.domain.LedgerEntryRepository$AccountTotal(e.accountId, e.balanceAfter)
            from LedgerEntry e where e.id in (
                select max(x.id) from LedgerEntry x
                where x.accountId in :accountIds and x.createdAt < :moment group by x.accountId)""")
    List<AccountTotal> findBalancesBefore(Collection<UUID> accountIds, Instant moment);
}
