package com.finedge.notification.service;

import com.finedge.common.messaging.EventEnvelope;
import com.finedge.common.messaging.EventReader;
import com.finedge.common.messaging.ProcessedEvents;
import com.finedge.fraud.api.FraudEvents.AccountFrozenForFraud;
import com.finedge.fraud.api.FraudEvents.FraudAlertClosed;
import com.finedge.fraud.api.FraudEvents.FraudAlertRaised;
import com.finedge.loan.api.LoanEvents.LoanApproved;
import com.finedge.loan.api.LoanEvents.LoanInstalmentOverdue;
import com.finedge.loan.api.LoanEvents.LoanInstalmentPaid;
import com.finedge.loan.api.LoanEvents.LoanLateFeeCharged;
import com.finedge.loan.api.LoanEvents.LoanRejected;
import com.finedge.notification.domain.Notification;
import com.finedge.notification.domain.NotificationRepository;
import com.finedge.notification.domain.NotificationType;
import com.finedge.transaction.api.TransactionEvents.DepositCompleted;
import com.finedge.transaction.api.TransactionEvents.InterestPaid;
import com.finedge.transaction.api.TransactionEvents.TopUpCompleted;
import com.finedge.transaction.api.TransactionEvents.TransferCompleted;
import com.finedge.transaction.api.TransactionEvents.TransferReversed;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Turns events into messages for customers. Unknown event types are ignored, so new ones do no harm. */
@Service
public class NotificationWriter {

    public static final String CONSUMER = "finedge-notifications";

    private final NotificationRepository notifications;
    private final ProcessedEvents processed;
    private final EventReader reader;

    NotificationWriter(NotificationRepository notifications, ProcessedEvents processed, EventReader reader) {
        this.notifications = notifications;
        this.processed = processed;
        this.reader = reader;
    }

    @Transactional
    public void handle(EventEnvelope event) {
        if (!processed.markFirstTime(CONSUMER, event.id())) {
            return;
        }
        switch (event.type()) {
            case "TransferCompleted" -> transfer(event, reader.data(event, TransferCompleted.class));
            case "TransferReversed" -> reversed(event, reader.data(event, TransferReversed.class));
            case "DepositCompleted" -> deposit(event, reader.data(event, DepositCompleted.class));
            case "TopUpCompleted" -> topUp(event, reader.data(event, TopUpCompleted.class));
            case "LoanApproved" -> loanApproved(event, reader.data(event, LoanApproved.class));
            case "LoanRejected" -> loanRejected(event, reader.data(event, LoanRejected.class));
            case "LoanInstalmentPaid" -> instalmentPaid(event, reader.data(event, LoanInstalmentPaid.class));
            case "LoanInstalmentOverdue" -> overdue(event, reader.data(event, LoanInstalmentOverdue.class));
            case "LoanLateFeeCharged" -> lateFee(event, reader.data(event, LoanLateFeeCharged.class));
            case "InterestPaid" -> interestPaid(event, reader.data(event, InterestPaid.class));
            case "FraudAlertRaised" -> alertRaised(event, reader.data(event, FraudAlertRaised.class));
            case "AccountFrozenForFraud" -> accountFrozen(event, reader.data(event, AccountFrozenForFraud.class));
            case "FraudAlertClosed" -> alertClosed(event, reader.data(event, FraudAlertClosed.class));
            default -> { }
        }
    }

    private void transfer(EventEnvelope event, TransferCompleted transfer) {
        save(event, transfer.senderUserId(), NotificationType.TRANSACTION, "Money sent",
                "You sent " + money(transfer.amount()) + " to account " + masked(transfer.toAccountNumber()) + ".");
        if (!transfer.betweenOwnAccounts()) {
            save(event, transfer.receiverUserId(), NotificationType.TRANSACTION, "Money received",
                    "You received " + money(transfer.amount()) + " in account "
                            + masked(transfer.toAccountNumber()) + ".");
        }
    }

    private void reversed(EventEnvelope event, TransferReversed reversal) {
        save(event, reversal.senderUserId(), NotificationType.TRANSACTION, "Money returned",
                money(reversal.amount()) + " of your transfer to account " + masked(reversal.receiverAccountNumber())
                        + " was returned to account " + masked(reversal.senderAccountNumber()) + ".");
        if (!reversal.betweenOwnAccounts()) {
            save(event, reversal.receiverUserId(), NotificationType.TRANSACTION, "Transfer reversed",
                    "The bank took " + money(reversal.amount()) + " from account "
                            + masked(reversal.receiverAccountNumber()) + " and returned it to its sender.");
        }
    }

    private void deposit(EventEnvelope event, DepositCompleted deposit) {
        save(event, deposit.receiverUserId(), NotificationType.TRANSACTION, "Cash deposited",
                money(deposit.amount()) + " was added to account " + masked(deposit.toAccountNumber()) + ".");
    }

    private void topUp(EventEnvelope event, TopUpCompleted topUp) {
        save(event, topUp.receiverUserId(), NotificationType.TRANSACTION, "Money added",
                money(topUp.amount()) + " was added to account " + masked(topUp.toAccountNumber())
                        + " with Razorpay (test mode).");
    }

    private void loanApproved(EventEnvelope event, LoanApproved loan) {
        save(event, loan.customerUserId(), NotificationType.LOAN, "Loan approved",
                "Your loan of " + money(loan.amount()) + " was paid out. You repay " + money(loan.monthlyInstalment())
                        + " a month for " + loan.termMonths() + " months.");
    }

    private void loanRejected(EventEnvelope event, LoanRejected loan) {
        save(event, loan.customerUserId(), NotificationType.LOAN, "Loan not approved",
                "Your application for " + money(loan.amount()) + " was not approved. Reason: " + loan.reason());
    }

    private void instalmentPaid(EventEnvelope event, LoanInstalmentPaid payment) {
        save(event, payment.customerUserId(), NotificationType.LOAN,
                payment.loanClosed() ? "Loan fully repaid" : "Instalment paid",
                (payment.automatic() ? "We collected instalment " : "We received instalment ")
                        + payment.instalmentNumber() + " of " + payment.termMonths() + ", " + money(payment.amount())
                        + lateFeePart(payment.lateFee()) + (payment.automatic() ? ", from your account." : "."));
    }

    /** Null in events that were written before late fees existed. */
    private static String lateFeePart(BigDecimal lateFee) {
        return lateFee == null || lateFee.signum() == 0 ? "" : " and a late fee of " + money(lateFee);
    }

    private void overdue(EventEnvelope event, LoanInstalmentOverdue instalment) {
        save(event, instalment.customerUserId(), NotificationType.LOAN, "Instalment overdue",
                "We could not collect instalment " + instalment.instalmentNumber() + " of "
                        + money(instalment.amount()) + ", due on " + instalment.dueDate()
                        + ". Pay it or add money by " + instalment.lastDayWithoutFee() + " to avoid a late fee.");
    }

    private void lateFee(EventEnvelope event, LoanLateFeeCharged charge) {
        save(event, charge.customerUserId(), NotificationType.LOAN, "Late fee charged",
                "Instalment " + charge.instalmentNumber() + " is still unpaid, so a late fee of "
                        + money(charge.lateFee()) + " was added. You now owe " + money(charge.amountDue()) + " for it.");
    }

    private void interestPaid(EventEnvelope event, InterestPaid interest) {
        save(event, interest.receiverUserId(), NotificationType.TRANSACTION, "Interest received",
                "You earned " + money(interest.amount()) + " interest on account "
                        + masked(interest.toAccountNumber()) + ".");
    }

    private void alertRaised(EventEnvelope event, FraudAlertRaised alert) {
        save(event, alert.customerUserId(), NotificationType.SECURITY, "Unusual transfer",
                "We are checking your transfer of " + money(alert.amount())
                        + ". If you did not make it, contact the bank now.");
    }

    private void accountFrozen(EventEnvelope event, AccountFrozenForFraud alert) {
        save(event, alert.customerUserId(), NotificationType.SECURITY, "Account frozen",
                "We froze your account to protect it while we check an unusual transfer. Contact the bank.");
    }

    private void alertClosed(EventEnvelope event, FraudAlertClosed alert) {
        String message = alert.confirmedFraud()
                ? "We confirmed that a transfer from your account was fraud. The account stays frozen. Contact the bank."
                : "We checked your unusual transfer and found no problem."
                        + (alert.accountUnfrozen() ? " Your account works again." : "");
        save(event, alert.customerUserId(), NotificationType.SECURITY, "Security check finished", message);
    }

    private void save(EventEnvelope event, UUID userId, NotificationType type, String title, String message) {
        notifications.save(new Notification(userId, type, title, message, event.occurredAt()));
    }

    private static String money(BigDecimal amount) {
        return "₹" + amount.toPlainString();
    }

    private static String masked(String accountNumber) {
        return "****" + accountNumber.substring(accountNumber.length() - 4);
    }
}
