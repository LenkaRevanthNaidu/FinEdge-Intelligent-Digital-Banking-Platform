package com.finedge.notification.service;

import com.finedge.auth.api.AuthEvents.CustomerLoggedIn;
import com.finedge.common.messaging.EventEnvelope;
import com.finedge.common.messaging.EventReader;
import com.finedge.transaction.api.TransactionEvents.DepositCompleted;
import com.finedge.transaction.api.TransactionEvents.InterestPaid;
import com.finedge.transaction.api.TransactionEvents.TopUpCompleted;
import com.finedge.transaction.api.TransactionEvents.TransferCompleted;
import com.finedge.transaction.api.TransactionEvents.TransferReversed;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Decides which mails an event causes and what they say. It sends nothing. */
@Component
class EmailComposer {

    private static final String NOT_YOU = "If this was not you, contact the bank at once.";
    private static final String QUESTIONS = "If you do not expect this, contact the bank.";

    private final EventReader reader;
    private final DateTimeFormatter time;

    EmailComposer(EventReader reader, @Value("${finedge.transactions.bank-zone}") ZoneId bankZone) {
        this.reader = reader;
        this.time = DateTimeFormatter.ofPattern("d MMM yyyy, h:mm a z", Locale.ENGLISH).withZone(bankZone);
    }

    /** The code goes into the text and not into the subject, which a locked phone may show to everybody. */
    EmailMessage confirmation(UUID userId, String code) {
        return new EmailMessage("confirmation", userId, "Confirm your email for FinEdge",
                "Type this code on your FinEdge profile page. After that you get mails about logins and money.",
                Map.of("Your code", code),
                "Never share the code. If you did not register at FinEdge, ignore this mail.");
    }

    /** Empty for events that cause no mail. */
    List<EmailMessage> compose(EventEnvelope event) {
        Instant at = event.occurredAt();
        return switch (event.type()) {
            case "CustomerLoggedIn" -> List.of(login(at, reader.data(event, CustomerLoggedIn.class)));
            case "TransferCompleted" -> transfer(at, reader.data(event, TransferCompleted.class));
            case "TransferReversed" -> reversal(at, reader.data(event, TransferReversed.class));
            case "DepositCompleted" -> {
                DepositCompleted deposit = reader.data(event, DepositCompleted.class);
                yield List.of(credit(deposit.receiverUserId(), deposit.amount(), deposit.toAccountNumber(),
                        "Cash deposit", at, deposit.transactionId()));
            }
            case "TopUpCompleted" -> {
                TopUpCompleted topUp = reader.data(event, TopUpCompleted.class);
                yield List.of(credit(topUp.receiverUserId(), topUp.amount(), topUp.toAccountNumber(),
                        "Razorpay (test mode)", at, topUp.transactionId()));
            }
            case "InterestPaid" -> {
                InterestPaid interest = reader.data(event, InterestPaid.class);
                yield List.of(credit(interest.receiverUserId(), interest.amount(), interest.toAccountNumber(),
                        "Savings interest", at, interest.transactionId()));
            }
            default -> List.of();
        };
    }

    private EmailMessage login(Instant at, CustomerLoggedIn login) {
        return new EmailMessage("login", login.userId(), "New login to your FinEdge account",
                "Someone logged in to your account with your password.", Map.of("Time", time.format(at)), NOT_YOU);
    }

    private List<EmailMessage> transfer(Instant at, TransferCompleted transfer) {
        String from = transfer.fromAccountNumber();
        String to = transfer.toAccountNumber();
        if (transfer.betweenOwnAccounts()) {
            Map<String, String> details = details("Amount", money(transfer.amount()), "From your account", masked(from),
                    "To your account", masked(to), at, transfer.transactionId());
            return List.of(new EmailMessage("debit", transfer.senderUserId(),
                    money(transfer.amount()) + " moved between your accounts",
                    "You moved money between your own accounts.", details, NOT_YOU));
        }
        return List.of(
                debit(transfer.senderUserId(), transfer.amount(), from, "Transfer to account " + masked(to), at,
                        transfer.transactionId(), NOT_YOU),
                credit(transfer.receiverUserId(), transfer.amount(), to, "Transfer received", at,
                        transfer.transactionId()));
    }

    /** The sender of the transfer gets the money back, so here the receiver is debited. */
    private List<EmailMessage> reversal(Instant at, TransferReversed reversal) {
        EmailMessage returned = credit(reversal.senderUserId(), reversal.amount(), reversal.senderAccountNumber(),
                "Your transfer was returned", at, reversal.reversalId());
        EmailMessage taken = debit(reversal.receiverUserId(), reversal.amount(), reversal.receiverAccountNumber(),
                "The bank returned a transfer to its sender", at, reversal.reversalId(), QUESTIONS);
        return List.of(returned, taken);
    }

    private EmailMessage debit(UUID userId, BigDecimal amount, String account, String reason, Instant at,
                               UUID reference, String advice) {
        return new EmailMessage("debit", userId, money(amount) + " debited from account " + masked(account),
                "Money left your account.", details("Amount debited", money(amount), "Account", masked(account),
                "Reason", reason, at, reference), advice);
    }

    private EmailMessage credit(UUID userId, BigDecimal amount, String account, String reason, Instant at,
                                UUID reference) {
        return new EmailMessage("credit", userId, money(amount) + " credited to account " + masked(account),
                "Money arrived in your account.", details("Amount credited", money(amount), "Account", masked(account),
                "Reason", reason, at, reference), QUESTIONS);
    }

    private Map<String, String> details(String name1, String value1, String name2, String value2, String name3,
                                        String value3, Instant at, UUID reference) {
        Map<String, String> details = new LinkedHashMap<>();
        details.put(name1, value1);
        details.put(name2, value2);
        details.put(name3, value3);
        details.put("Time", time.format(at));
        details.put("Reference", reference.toString());
        return details;
    }

    private static String money(BigDecimal amount) {
        return "₹" + amount.toPlainString();
    }

    private static String masked(String accountNumber) {
        return "****" + accountNumber.substring(accountNumber.length() - 4);
    }
}
