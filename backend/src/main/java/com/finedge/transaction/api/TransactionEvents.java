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

    /** The sender is the one who gets the money back. amount can be less than the whole transfer. */
    record TransferReversed(UUID reversalId, UUID transferId, UUID senderUserId, String senderAccountNumber,
                            UUID receiverUserId, String receiverAccountNumber, BigDecimal amount,
                            boolean betweenOwnAccounts) {
    }

    /** The customer confirmed the email address, so the one-time code goes there. The code itself is not in here. */
    record TransferCodeRequested(UUID userId, UUID otpId, BigDecimal amount, String toAccountNumber) {
    }

    record DepositCompleted(UUID transactionId, UUID receiverUserId, String toAccountNumber, BigDecimal amount) {
    }

    record InterestPaid(UUID transactionId, UUID receiverUserId, String toAccountNumber, BigDecimal amount) {
    }

    record TopUpCompleted(UUID transactionId, UUID receiverUserId, String toAccountNumber, BigDecimal amount) {
    }
}
