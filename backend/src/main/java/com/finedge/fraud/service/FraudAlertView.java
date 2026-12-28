package com.finedge.fraud.service;

import com.finedge.fraud.domain.FraudAlert;
import com.finedge.fraud.domain.FraudAlertStatus;
import com.finedge.fraud.domain.FraudInvestigation;
import com.finedge.fraud.domain.FraudRule;
import com.finedge.fraud.domain.FraudSeverity;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** investigation is null while the alert is open. returnedAmount is how much the sender got back so far. */
public record FraudAlertView(UUID id, UUID transactionId, UUID customerId, String accountNumber, BigDecimal amount,
                             int riskScore, FraudSeverity severity, List<FraudRule> reasons, FraudAlertStatus status,
                             Instant createdAt, BigDecimal returnedAmount, Investigation investigation) {

    public record Investigation(UUID analystId, boolean frozeAccount, String notes, Instant startedAt,
                                Instant closedAt) {
    }

    static FraudAlertView from(FraudAlert alert, String accountNumber, BigDecimal returnedAmount) {
        return new FraudAlertView(alert.getId(), alert.getTransactionId(), alert.getCustomerId(), accountNumber,
                alert.getAmount(), alert.getRiskScore(), alert.getSeverity(), alert.getReasons(), alert.getStatus(),
                alert.getCreatedAt(), returnedAmount, investigation(alert.getInvestigation()));
    }

    private static Investigation investigation(FraudInvestigation found) {
        return found == null ? null : new Investigation(found.getAnalystId(), found.isFrozeAccount(),
                found.getNotes(), found.getStartedAt(), found.getClosedAt());
    }
}
