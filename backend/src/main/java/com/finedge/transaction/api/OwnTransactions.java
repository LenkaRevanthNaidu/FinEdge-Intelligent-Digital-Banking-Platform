package com.finedge.transaction.api;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Read-only, for showing. */
public interface OwnTransactions {

    /** type is a TransactionType, such as LOAN_REPAYMENT. */
    record OwnTransaction(String type, boolean incoming, BigDecimal amount, Instant createdAt) {
    }

    /** Newest first. Refuses an account that the user may not see. */
    List<OwnTransaction> latest(UUID userId, UUID accountId, int count);
}
