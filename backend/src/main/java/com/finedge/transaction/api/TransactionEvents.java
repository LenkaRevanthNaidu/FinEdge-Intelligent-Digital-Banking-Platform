package com.finedge.transaction.api;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Kafka events of this module. Other modules read them, so add fields but do not rename or remove any. */
public interface TransactionEvents {

    String TOPIC = "finedge.transactions";

    /** beneficiaryAddedAt is null when the customer moved money between their own accounts. */
    record TransferCompleted(UUID transactionId, UUID senderUserId, UUID senderCustomerId, UUID fromAccountId,
                             String fromAccountNumber, UUID receiverUserId, String toAccountNumber,
                             BigDecimal amount, BigDecimal balanceAfter, boolean betweenOwnAccounts,
                             Instant beneficiaryAddedAt, Instant completedAt) {
    }

    record DepositCompleted(UUID transactionId, UUID receiverUserId, String toAccountNumber, BigDecimal amount) {
    }

    record InterestPaid(UUID transactionId, UUID receiverUserId, String toAccountNumber, BigDecimal amount) {
    }

    record TopUpCompleted(UUID transactionId, UUID receiverUserId, String toAccountNumber, BigDecimal amount) {
    }
}
