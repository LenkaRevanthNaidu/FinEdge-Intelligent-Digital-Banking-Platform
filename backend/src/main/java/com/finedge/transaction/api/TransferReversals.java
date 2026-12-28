package com.finedge.transaction.api;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/** Returns the money of a transfer to its sender with a new, opposite transaction. */
public interface TransferReversals {

    /**
     * amount moved now, returnedInTotal over all reversals of this transfer, remaining is still missing.
     * replayed is true when the same request had already been done and nothing new happened.
     */
    record Reversal(UUID reversalId, UUID transferId, BigDecimal amount, BigDecimal returnedInTotal,
                    BigDecimal remaining, boolean replayed) {
    }

    /** For confirmed fraud, so it also works on frozen accounts. Joins the caller's transaction. */
    Reversal reverseFraud(UUID analystId, String idempotencyKey, UUID transferId);

    /** Returned money by transfer id. Transfers without a reversal are left out. */
    Map<UUID, BigDecimal> returned(Collection<UUID> transferIds);
}
