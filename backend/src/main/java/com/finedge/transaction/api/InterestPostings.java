package com.finedge.transaction.api;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** What the calculation of savings interest needs from the ledger. */
public interface InterestPostings {

    /** Balances just before this moment, read from the ledger. Accounts without any entry are left out. */
    Map<UUID, BigDecimal> balancesBefore(Collection<UUID> accountIds, Instant moment);

    /** Joins the caller's transaction and returns its id. Empty when the account is frozen. */
    Optional<UUID> pay(UUID accountId, UUID ownerUserId, BigDecimal amount, LocalDate upTo);
}
