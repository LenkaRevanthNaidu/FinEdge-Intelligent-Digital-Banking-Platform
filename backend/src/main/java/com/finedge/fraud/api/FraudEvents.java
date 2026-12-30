package com.finedge.fraud.api;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Kafka events of this module. Add fields if needed, but do not rename or remove any. */
public interface FraudEvents {

    String TOPIC = "finedge.fraud";

    /** Everything after riskScore is null in events that were written before 30 December 2026. */
    record FraudAlertRaised(UUID alertId, UUID customerUserId, BigDecimal amount, int riskScore, UUID transactionId,
                            String fromAccountNumber, UUID receiverUserId, String toAccountNumber,
                            Instant transferredAt, List<String> reasons) {
    }

    record AccountFrozenForFraud(UUID alertId, UUID customerUserId) {
    }

    /** accountUnfrozen is true when the investigation had frozen the account and now released it. */
    record FraudAlertClosed(UUID alertId, UUID customerUserId, boolean confirmedFraud, boolean accountUnfrozen) {
    }
}
