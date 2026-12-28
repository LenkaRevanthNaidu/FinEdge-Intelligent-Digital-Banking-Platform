package com.finedge.loan.api;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

/** Paying an instalment with money that comes from outside FinEdge. */
public interface LoanInstalments {

    /** amount includes a late fee. accountId is the customer's account that the loan was paid into. */
    record InstalmentDue(BigDecimal amount, UUID accountId) {
    }

    /** Refuses a loan of someone else, a paid instalment, and one with unpaid instalments before it. */
    InstalmentDue due(UUID userId, UUID loanId, int number);

    /**
     * Records a payment that Razorpay collected and returns the ledger transaction. Empty when the instalment
     * was paid in the meantime, or when a late fee was added and the paid amount no longer covers it. Joins the
     * caller's transaction.
     */
    Optional<UUID> payOnline(UUID userId, UUID loanId, int number, BigDecimal paid);
}
