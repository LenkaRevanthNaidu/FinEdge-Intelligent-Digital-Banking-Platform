package com.finedge.transaction.api;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

/** Moves loan money through the ledger. All methods join the caller's transaction and return its id. */
public interface LoanPostings {

    /** lateFee is zero for a punctual instalment. It is booked as a transaction of its own. */
    record Instalment(UUID loanId, int number, UUID customerUserId, BigDecimal amount, BigDecimal lateFee) {

        public BigDecimal total() {
            return amount.add(lateFee);
        }
    }

    UUID payOut(UUID loanId, UUID officerId, UUID toAccountId, BigDecimal amount);

    UUID collect(Instalment instalment, UUID fromAccountId);

    /** Empty, instead of an error, when the account is frozen or holds too little. Then nothing is moved. */
    Optional<UUID> collectIfPossible(Instalment instalment, UUID fromAccountId);

    /** The same instalment, paid to Razorpay instead of from a FinEdge account. */
    UUID collectOnline(Instalment instalment);
}
