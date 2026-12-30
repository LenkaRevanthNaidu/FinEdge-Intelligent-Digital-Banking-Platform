package com.finedge.notification.service;

import com.finedge.auth.api.AuthEvents.CustomerLoggedIn;
import com.finedge.auth.api.AuthEvents.EmailConfirmationRequested;
import com.finedge.auth.api.AuthEvents.PasswordChanged;
import com.finedge.auth.api.AuthEvents.PasswordResetRequested;
import com.finedge.auth.api.AuthEvents.StaffLoggedIn;
import com.finedge.auth.api.EmailCodes;
import com.finedge.auth.api.PasswordResetLinks;
import com.finedge.auth.api.UserEmails;
import com.finedge.auth.api.UserEmails.Address;
import com.finedge.common.messaging.EventEnvelope;
import com.finedge.common.messaging.EventReader;
import com.finedge.customer.api.CustomerDirectory;
import com.finedge.customer.api.CustomerDirectory.CustomerSummary;
import com.finedge.customer.api.CustomerEvents.KycSubmitted;
import com.finedge.fraud.api.FraudEvents.FraudAlertRaised;
import com.finedge.transaction.api.TransactionEvents.DepositCompleted;
import com.finedge.transaction.api.TransactionEvents.InterestPaid;
import com.finedge.transaction.api.TransactionEvents.TopUpCompleted;
import com.finedge.transaction.api.TransactionEvents.TransferCodeRequested;
import com.finedge.transaction.api.TransactionEvents.TransferCompleted;
import com.finedge.transaction.api.TransactionEvents.TransferReversed;
import com.finedge.transaction.api.TransferCodes;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Decides which mails an event causes and what they say. It sends nothing. A code is never in the subject,
 * because a locked phone may show that to everybody.
 */
@Component
class EmailComposer {

    private static final String NOT_YOU = "If this was not you, contact the bank at once.";
    private static final String QUESTIONS = "If you do not expect this, contact the bank.";

    private final EventReader reader;
    private final EmailCodes emailCodes;
    private final PasswordResetLinks resetLinks;
    private final TransferCodes transferCodes;
    private final CustomerDirectory customers;
    private final UserEmails emails;
    private final DateTimeFormatter time;

    EmailComposer(EventReader reader, EmailCodes emailCodes, PasswordResetLinks resetLinks,
                  TransferCodes transferCodes, CustomerDirectory customers, UserEmails emails,
                  @Value("${finedge.transactions.bank-zone}") ZoneId bankZone) {
        this.reader = reader;
        this.emailCodes = emailCodes;
        this.resetLinks = resetLinks;
        this.transferCodes = transferCodes;
        this.customers = customers;
        this.emails = emails;
        this.time = DateTimeFormatter.ofPattern("d MMM yyyy, h:mm a z", Locale.ENGLISH).withZone(bankZone);
    }

    /** Empty for events that cause no mail. */
    List<EmailDraft> compose(EventEnvelope event) {
        return switch (event.type()) {
            case "EmailConfirmationRequested" -> List.of(confirmation(reader.data(event, EmailConfirmationRequested.class)));
            case "PasswordResetRequested" -> List.of(passwordReset(reader.data(event, PasswordResetRequested.class)));
            case "TransferCodeRequested" -> List.of(transferCode(reader.data(event, TransferCodeRequested.class)));
            case "FraudAlertRaised" -> fraudAlert(reader.data(event, FraudAlertRaised.class));
            case "KycSubmitted" -> List.of(kycSubmitted(event.occurredAt(), reader.data(event, KycSubmitted.class)));
            case "StaffLoggedIn" -> List.of(staffLogin(event.occurredAt(), reader.data(event, StaffLoggedIn.class)));
            default -> messages(event).stream().map(EmailDraft::of).toList();
        };
    }

    /** The only mail that goes to an address that is not confirmed yet. */
    private EmailDraft confirmation(EmailConfirmationRequested request) {
        return new EmailDraft("confirmation", request.userId(), false,
                () -> emailCodes.newCode(request.confirmationId()).map(code -> new EmailMessage("confirmation", request.userId(),
                        "Confirm your email for FinEdge",
                        "Type this code on your FinEdge profile page. After that you get mails about logins and money.",
                        Map.of("Your code", code),
                        "Never share the code. If you did not register at FinEdge, ignore this mail.")));
    }

    private EmailDraft passwordReset(PasswordResetRequested request) {
        return new EmailDraft("reset", request.userId(), true,
                () -> resetLinks.newLink(request.resetId()).map(link -> new EmailMessage("reset", request.userId(),
                        "Choose a new FinEdge password", "You asked for a new password. Open this page to choose it.",
                        Map.of("The link works", "once, for a short time"),
                        "If you did not ask for this, do nothing. Your password stays the same.", link)));
    }

    /** Names the amount and the receiver, so the customer notices when somebody has changed the transfer. */
    private EmailDraft transferCode(TransferCodeRequested request) {
        return new EmailDraft("transfer-code", request.userId(), true,
                () -> transferCodes.newCode(request.otpId()).map(code -> {
                    Map<String, String> details = new LinkedHashMap<>();
                    details.put("Your code", code);
                    details.put("Amount", money(request.amount()));
                    details.put("To account", masked(request.toAccountNumber()));
                    return new EmailMessage("transfer-code", request.userId(), "Your code for a FinEdge transfer",
                            "Type this code to send the money. It works for a few minutes and for this transfer only.",
                            details, "Never share the code. " + NOT_YOU);
                }));
    }

    /** For the bank and not for the customer. An event from before the update does not know the accounts. */
    private List<EmailDraft> fraudAlert(FraudAlertRaised alert) {
        if (alert.fromAccountNumber() == null) {
            return List.of();
        }
        Map<String, String> details = new LinkedHashMap<>();
        details.put("Amount", money(alert.amount()));
        details.put("From", nameOf(alert.customerUserId()) + ", account " + masked(alert.fromAccountNumber()));
        details.put("To", nameOf(alert.receiverUserId()) + ", account " + masked(alert.toAccountNumber()));
        details.put("Time", time.format(alert.transferredAt()));
        details.put("Why", alert.reasons().stream().map(EmailComposer::readable).collect(Collectors.joining(", ")));
        details.put("Risk score", alert.riskScore() + " of 100");
        details.put("Reference", alert.transactionId().toString());
        return List.of(EmailDraft.toTheBank(new EmailMessage("fraud-alert", null,
                "Suspicious transfer of " + money(alert.amount()), "FinEdge flagged a transfer as suspicious.", details,
                "The money has already moved. Log in to FinEdge as a fraud analyst to check it.")));
    }

    private EmailDraft kycSubmitted(Instant at, KycSubmitted kyc) {
        Map<String, String> details = new LinkedHashMap<>();
        details.put("Customer", nameOf(kyc.customerUserId()));
        details.put("Time", time.format(at));
        details.put("Reference", kyc.submissionId().toString());
        return EmailDraft.toTheBank(new EmailMessage("kyc", null, "New KYC documents to review",
                "A customer sent identity documents and waits for the review.", details,
                "Log in to FinEdge to see them. An administrator assigns the customer, a bank employee reviews."));
    }

    private EmailDraft staffLogin(Instant at, StaffLoggedIn login) {
        Map<String, String> details = new LinkedHashMap<>();
        details.put("Login", emails.addressOf(login.userId()).map(Address::email).orElse("Unknown"));
        details.put("Role", login.roles().stream().map(EmailComposer::readable).collect(Collectors.joining(", ")));
        details.put("Time", time.format(at));
        return EmailDraft.toTheBank(new EmailMessage("staff-login", null, "Staff login to FinEdge",
                "Someone logged in with a staff account.", details,
                "If nobody of the staff did this, disable the login on the Users page."));
    }

    private String nameOf(UUID userId) {
        return customers.findByUserId(userId).map(CustomerSummary::fullName).orElse("Unknown");
    }

    /** NEW_BENEFICIARY becomes "new beneficiary". */
    private static String readable(String code) {
        return code.toLowerCase(Locale.ROOT).replace('_', ' ');
    }

    private List<EmailMessage> messages(EventEnvelope event) {
        Instant at = event.occurredAt();
        return switch (event.type()) {
            case "PasswordChanged" -> List.of(passwordChanged(at, reader.data(event, PasswordChanged.class)));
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

    private EmailMessage passwordChanged(Instant at, PasswordChanged change) {
        return new EmailMessage("password", change.userId(), "Your FinEdge password was changed",
                "You are logged out everywhere. Log in with the new password.", Map.of("Time", time.format(at)), NOT_YOU);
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
