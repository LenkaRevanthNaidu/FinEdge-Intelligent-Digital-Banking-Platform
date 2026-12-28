package com.finedge.transaction.service;

import com.finedge.transaction.domain.TransactionType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * balanceAfter belongs to the caller's side: the sender of a transfer or the account that got a deposit.
 * replayed is true when the same request had already been done and nothing new happened.
 */
public record TransactionReceipt(UUID transactionId, TransactionType type, String fromAccountNumber,
                                 String toAccountNumber, BigDecimal amount, String description,
                                 BigDecimal balanceAfter, Instant createdAt, boolean replayed) {
}
