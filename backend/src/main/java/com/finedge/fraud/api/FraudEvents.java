package com.finedge.fraud.api;

import java.math.BigDecimal;
import java.util.UUID;

/** Kafka events of this module. Add fields if needed, but do not rename or remove any. */
public interface FraudEvents {

    String TOPIC = "finedge.fraud";

    record FraudAlertRaised(UUID alertId, UUID customerUserId, BigDecimal amount, int riskScore) {
    }

    record AccountFrozenForFraud(UUID alertId, UUID customerUserId) {
    }

    /** accountUnfrozen is true when the investigation had frozen the account and now released it. */
    record FraudAlertClosed(UUID alertId, UUID customerUserId, boolean confirmedFraud, boolean accountUnfrozen) {
    }
}
