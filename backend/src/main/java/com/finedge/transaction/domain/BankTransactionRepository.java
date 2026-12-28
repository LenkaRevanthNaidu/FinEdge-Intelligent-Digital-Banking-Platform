package com.finedge.transaction.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/** No delete method: transactions are permanent. */
public interface BankTransactionRepository extends Repository<BankTransaction, UUID> {

    BankTransaction saveAndFlush(BankTransaction transaction);

    Optional<BankTransaction> findById(UUID id);

    long count();

    Optional<BankTransaction> findByInitiatedByAndIdempotencyKey(UUID initiatedBy, String idempotencyKey);

    /** Should always be empty. A left join also finds transactions that have no entries at all. */
    @Query("""
            select t.id from BankTransaction t left join LedgerEntry e on e.transaction = t
            group by t.id
            having count(e.id) < 2
                or sum(case when e.direction = EntryDirection.CREDIT then e.amount else -e.amount end) <> 0""")
    List<UUID> findUnbalanced();
}
