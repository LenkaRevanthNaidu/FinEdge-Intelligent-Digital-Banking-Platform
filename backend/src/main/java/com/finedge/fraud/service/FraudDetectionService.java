package com.finedge.fraud.service;

import com.finedge.common.audit.AuditService;
import com.finedge.common.messaging.EventOutbox;
import com.finedge.common.messaging.ProcessedEvents;
import com.finedge.fraud.api.FraudEvents;
import com.finedge.fraud.api.FraudEvents.FraudAlertRaised;
import com.finedge.fraud.domain.FraudAlert;
import com.finedge.fraud.domain.FraudAlertRepository;
import com.finedge.fraud.service.FraudScorer.Assessment;
import com.finedge.transaction.api.TransactionEvents.TransferCompleted;
import com.finedge.transaction.api.TransferHistory;
import java.time.Clock;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Checks transfers after they happened. It raises alerts but never blocks a transfer or moves money. */
@Service
public class FraudDetectionService {

    public static final String CONSUMER = "finedge-fraud";

    private final FraudScorer scorer;
    private final FraudProperties rules;
    private final TransferHistory history;
    private final FraudAlertRepository alerts;
    private final ProcessedEvents processed;
    private final EventOutbox outbox;
    private final AuditService audit;
    private final Clock clock;

    FraudDetectionService(FraudScorer scorer, FraudProperties rules, TransferHistory history,
                          FraudAlertRepository alerts, ProcessedEvents processed, EventOutbox outbox,
                          AuditService audit, Clock clock) {
        this.scorer = scorer;
        this.rules = rules;
        this.history = history;
        this.alerts = alerts;
        this.processed = processed;
        this.outbox = outbox;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional
    public void check(UUID eventId, TransferCompleted transfer) {
        if (!processed.markFirstTime(CONSUMER, eventId) || transfer.betweenOwnAccounts()) {
            return;
        }
        // Counted at the time of the transfer, not now, so a late delivery gives the same score.
        long recent = history.countSent(transfer.fromAccountId(),
                transfer.completedAt().minus(rules.velocity().window()), transfer.completedAt());
        Assessment assessment = scorer.assess(transfer, recent);
        if (!assessment.suspicious()) {
            return;
        }
        FraudAlert alert = alerts.saveAndFlush(new FraudAlert(transfer.transactionId(), transfer.fromAccountId(),
                transfer.senderCustomerId(), transfer.amount(), assessment.score(), assessment.severity(),
                assessment.reasons(), clock.instant()));
        audit.record(null, "FRAUD_ALERT_RAISED", "FRAUD_ALERT", alert.getId(), Map.of("score", assessment.score()));
        outbox.add(FraudEvents.TOPIC, transfer.senderCustomerId(), new FraudAlertRaised(alert.getId(),
                transfer.senderUserId(), transfer.amount(), assessment.score(), transfer.transactionId(),
                transfer.fromAccountNumber(), transfer.receiverUserId(), transfer.toAccountNumber(),
                transfer.completedAt(), assessment.reasons().stream().map(Enum::name).toList()));
    }
}
