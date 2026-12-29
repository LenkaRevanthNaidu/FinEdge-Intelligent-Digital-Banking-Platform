package com.finedge.account.api;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * The only way to change a balance. All changing methods must run inside the caller's transaction,
 * so the balances and the ledger entries are saved together or not at all.
 */
public interface AccountPostings {

    /** The bank's cash drawer, the other side of every cash deposit. Created by migration V6. */
    UUID CASH_ACCOUNT_ID = new UUID(0, 1);

    /** Where loans are paid from and repaid to. Created by migration V8. */
    UUID LOAN_ACCOUNT_ID = new UUID(0, 2);

    /** What Razorpay owes the bank, the other side of every top-up. Created by migration V12. */
    UUID RAZORPAY_ACCOUNT_ID = new UUID(0, 3);

    /** What the bank spends on interest for savings accounts. Created by migration V14. */
    UUID INTEREST_ACCOUNT_ID = new UUID(0, 4);

    /** Late fees that the bank earned. Created by migration V14. */
    UUID FEE_ACCOUNT_ID = new UUID(0, 5);

    /** Makes other transactions wait until this one ends. Always lock every account in one call. */
    void lock(Collection<UUID> accountIds);

    /** Whether debit would succeed. Only reliable for a locked account. */
    boolean canDebit(UUID accountId, BigDecimal amount);

    /** Fails with the error that moving this amount between two locked accounts would give, but moves nothing. */
    void requireCanMove(UUID fromAccountId, UUID toAccountId, BigDecimal amount);

    /** The balance of a locked account. */
    BigDecimal balance(UUID accountId);

    /** Takes money out of a locked account and returns the new balance. */
    BigDecimal debit(UUID accountId, BigDecimal amount);

    /** Puts money into a locked account and returns the new balance. */
    BigDecimal credit(UUID accountId, BigDecimal amount);

    /** Only for returning stolen money: confirmed fraud leaves accounts frozen. Never makes a balance negative. */
    BigDecimal debitEvenIfFrozen(UUID accountId, BigDecimal amount);

    BigDecimal creditEvenIfFrozen(UUID accountId, BigDecimal amount);

    /** Every stored balance, for reconciliation. */
    Map<UUID, BigDecimal> storedBalances();
}
