package com.finedge.transaction.api;

import java.time.Instant;
import java.util.UUID;

/** For the fraud module's velocity rule. */
public interface TransferHistory {

    /** Transfers sent from this account after the first moment, up to and including the second. */
    long countSent(UUID accountId, Instant after, Instant until);
}
