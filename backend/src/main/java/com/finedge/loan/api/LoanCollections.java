package com.finedge.loan.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** The loan part of closing a bank day. */
public interface LoanCollections {

    /** overdue counts instalments that became overdue now, not those that already were. */
    record Outcome(int collected, BigDecimal amountCollected, int overdue, BigDecimal lateFees) {
    }

    /** Loans with an unpaid instalment that was due on this day or before. */
    List<UUID> loansToCollect(LocalDate day);

    /**
     * Collects what is due from the account that the loan was paid into. What cannot be collected becomes
     * overdue, and later gets a late fee. Always a transaction of its own. Running it again for the same day
     * is harmless.
     */
    Outcome collect(UUID loanId, LocalDate day);
}
