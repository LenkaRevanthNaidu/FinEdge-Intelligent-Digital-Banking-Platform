package com.finedge.transaction.api;

import java.math.BigDecimal;
import java.util.UUID;

/** Moves loan money through the ledger. All methods join the caller's transaction and return its id. */
public interface LoanPostings {

    UUID payOut(UUID loanId, UUID officerId, UUID toAccountId, BigDecimal amount);

    UUID collect(UUID loanId, int instalmentNumber, UUID customerUserId, UUID fromAccountId, BigDecimal amount);

    /** The same instalment, paid to Razorpay instead of from a FinEdge account. */
    UUID collectOnline(UUID loanId, int instalmentNumber, UUID customerUserId, BigDecimal amount);
}
