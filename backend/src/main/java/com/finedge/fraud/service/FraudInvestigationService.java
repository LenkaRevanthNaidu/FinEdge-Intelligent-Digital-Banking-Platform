package com.finedge.fraud.service;

import com.finedge.account.api.AccountDirectory;
import com.finedge.account.api.AccountFreezing;
import com.finedge.common.audit.AuditService;
import com.finedge.common.error.ApiException;
import com.finedge.common.messaging.EventOutbox;
import com.finedge.customer.api.CustomerDirectory;
import com.finedge.fraud.api.FraudEvents;
import com.finedge.fraud.api.FraudEvents.AccountFrozenForFraud;
import com.finedge.fraud.api.FraudEvents.FraudAlertClosed;
import com.finedge.fraud.domain.FraudAlert;
import com.finedge.fraud.domain.FraudAlertRepository;
import com.finedge.fraud.domain.FraudAlertStatus;
import com.finedge.transaction.api.TransferReversals;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What a fraud analyst does with an alert: take it, freeze the account if needed, decide. */
@Service
public class FraudInvestigationService {

    private final FraudAlertRepository alerts;
    private final AccountDirectory accounts;
    private final AccountFreezing freezing;
    private final CustomerDirectory customers;
    private final TransferReversals reversals;
    private final AuditService audit;
    private final EventOutbox outbox;
    private final Clock clock;

    FraudInvestigationService(FraudAlertRepository alerts, AccountDirectory accounts, AccountFreezing freezing,
                              CustomerDirectory customers, TransferReversals reversals, AuditService audit,
                              EventOutbox outbox, Clock clock) {
        this.alerts = alerts;
        this.accounts = accounts;
        this.freezing = freezing;
        this.customers = customers;
        this.reversals = reversals;
        this.audit = audit;
        this.outbox = outbox;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Page<FraudAlertView> list(FraudAlertStatus status, int page, int size) {
        Page<FraudAlert> found = alerts.findByStatusOrderByRiskScoreDescCreatedAt(status, PageRequest.of(page, size));
        Map<UUID, String> numbers = accounts.accountNumbers(
                found.getContent().stream().map(FraudAlert::getAccountId).distinct().toList());
        Map<UUID, BigDecimal> returned = reversals.returned(
                found.getContent().stream().map(FraudAlert::getTransactionId).toList());
        return found.map(alert -> FraudAlertView.from(alert, numbers.get(alert.getAccountId()),
                returned.getOrDefault(alert.getTransactionId(), BigDecimal.ZERO.setScale(2))));
    }

    @Transactional(readOnly = true)
    public FraudAlertView get(UUID alertId) {
        return view(alert(alertId));
    }

    @Transactional
    public FraudAlertView start(UUID analystId, UUID alertId) {
        FraudAlert alert = alert(alertId);
        alert.startInvestigation(analystId, clock.instant());
        audit.record(analystId, "FRAUD_INVESTIGATION_STARTED", "FRAUD_ALERT", alertId, Map.of());
        return view(alert);
    }

    @Transactional
    public FraudAlertView freezeAccount(UUID analystId, UUID alertId) {
        FraudAlert alert = alert(alertId);
        alert.requireInvestigatedBy(analystId);
        freeze(analystId, alert);
        return view(alert);
    }

    /** Confirmed fraud always leaves the account frozen. A false alarm releases only our own freeze. */
    @Transactional
    public FraudAlertView close(UUID analystId, UUID alertId, boolean confirmedFraud, String notes) {
        FraudAlert alert = alert(alertId);
        alert.requireInvestigatedBy(analystId);
        boolean release = !confirmedFraud && alert.getInvestigation().isFrozeAccount();
        if (confirmedFraud) {
            freeze(analystId, alert);
        } else if (release) {
            freezing.unfreeze(alert.getAccountId(), analystId, "Fraud alert was a false alarm");
        }
        alert.close(confirmedFraud, notes.strip(), clock.instant());
        audit.record(analystId, "FRAUD_ALERT_CLOSED", "FRAUD_ALERT", alertId, Map.of("result", alert.getStatus().name()));
        outbox.add(FraudEvents.TOPIC, alert.getCustomerId(),
                new FraudAlertClosed(alertId, ownerOf(alert), confirmedFraud, release));
        return view(alert);
    }

    /** A step of its own after close, because the receiver may have money for the rest only later. */
    @Transactional
    public FraudAlertView returnMoney(UUID analystId, String idempotencyKey, UUID alertId) {
        FraudAlert alert = alert(alertId);
        alert.requireConfirmedBy(analystId);
        reversals.reverseFraud(analystId, idempotencyKey, alert.getTransactionId());
        return view(alert);
    }

    private void freeze(UUID analystId, FraudAlert alert) {
        if (freezing.freeze(alert.getAccountId(), analystId, "Fraud alert " + alert.getId())) {
            alert.recordFreeze();
            outbox.add(FraudEvents.TOPIC, alert.getCustomerId(),
                    new AccountFrozenForFraud(alert.getId(), ownerOf(alert)));
        }
    }

    private UUID ownerOf(FraudAlert alert) {
        return customers.findById(alert.getCustomerId()).orElseThrow().userId();
    }

    private FraudAlertView view(FraudAlert alert) {
        return FraudAlertView.from(alert,
                accounts.accountNumbers(List.of(alert.getAccountId())).get(alert.getAccountId()),
                reversals.returned(List.of(alert.getTransactionId()))
                        .getOrDefault(alert.getTransactionId(), BigDecimal.ZERO.setScale(2)));
    }

    private FraudAlert alert(UUID alertId) {
        return alerts.findById(alertId).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "ALERT_NOT_FOUND", "Fraud alert not found."));
    }
}
