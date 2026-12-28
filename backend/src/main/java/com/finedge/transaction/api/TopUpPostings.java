package com.finedge.transaction.api;

import java.math.BigDecimal;
import java.util.UUID;

/** Puts a customer's online payment into the ledger. Joins the caller's transaction and returns its id. */
public interface TopUpPostings {

    UUID receive(UUID paymentOrderId, UUID customerUserId, UUID toAccountId, BigDecimal amount);
}
