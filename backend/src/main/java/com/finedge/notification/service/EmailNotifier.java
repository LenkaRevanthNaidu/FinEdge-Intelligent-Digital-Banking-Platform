package com.finedge.notification.service;

import com.finedge.auth.api.AuthEvents.EmailConfirmationRequested;
import com.finedge.auth.api.EmailCodes;
import com.finedge.auth.api.UserEmails;
import com.finedge.auth.api.UserEmails.Address;
import com.finedge.common.messaging.EventEnvelope;
import com.finedge.common.messaging.EventReader;
import com.finedge.common.messaging.ProcessedEvents;
import java.time.Clock;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Sends the mails of an event, each one once. An exception makes Kafka deliver the event again later.
 * Until a customer has confirmed the address, it may belong to a stranger and gets only the confirmation mail.
 */
@Service
public class EmailNotifier {

    public static final String CONSUMER = "finedge-emails";

    private static final Logger log = LoggerFactory.getLogger(EmailNotifier.class);

    private final MailProperties properties;
    private final EmailComposer composer;
    private final UserEmails emails;
    private final EmailCodes codes;
    private final EventReader reader;
    private final ProcessedEvents processed;
    private final EmailSender sender;
    private final TransactionOperations transaction;
    private final Clock clock;

    EmailNotifier(MailProperties properties, EmailComposer composer, UserEmails emails, EmailCodes codes,
                  EventReader reader, ProcessedEvents processed, EmailSender sender, TransactionOperations transaction, Clock clock) {
        this.properties = properties;
        this.composer = composer;
        this.emails = emails;
        this.codes = codes;
        this.reader = reader;
        this.processed = processed;
        this.sender = sender;
        this.transaction = transaction;
        this.clock = clock;
    }

    public void handle(EventEnvelope event) {
        // A new consumer group starts with the oldest event in Kafka. Nobody wants mails about last week.
        if (!properties.enabled() || event.occurredAt() == null
                || event.occurredAt().isBefore(clock.instant().minus(properties.maxAge()))) {
            return;
        }
        if (event.type().equals(EmailConfirmationRequested.class.getSimpleName())) {
            confirm(event, reader.data(event, EmailConfirmationRequested.class));
            return;
        }
        MailException failure = null;
        for (EmailMessage message : composer.compose(event)) {
            try {
                deliver(event, message);
            } catch (MailException ex) {
                failure = ex;   // the other person's mail may still work
            }
        }
        if (failure != null) {
            throw failure;
        }
    }

    /** The code is made and stored in the same transaction, so a mail that fails leaves no code behind. */
    private void confirm(EventEnvelope event, EmailConfirmationRequested request) {
        transaction.executeWithoutResult(status -> {
            if (processed.markFirstTime(CONSUMER + "-confirmation", event.id())) {
                emails.addressOf(request.userId()).ifPresent(address -> codes.newCode(request.confirmationId())
                        .ifPresent(code -> sender.send(address.email(), composer.confirmation(request.userId(), code))));
            }
        });
    }

    private void deliver(EventEnvelope event, EmailMessage message) {
        Optional<Address> address = emails.addressOf(message.userId());
        if (address.isEmpty()) {
            return;
        }
        if (!address.get().confirmed() && !properties.testInbox()) {
            log.info("No mail for user {}: the email address is not confirmed", message.userId());
            return;
        }
        // Each mail has its own mark and its own transaction. If the second mail of a transfer fails, the
        // retry does not repeat the first one. A failed send rolls its mark back.
        transaction.executeWithoutResult(status -> {
            if (processed.markFirstTime(CONSUMER + "-" + message.part(), event.id())) {
                sender.send(address.get().email(), message);
            }
        });
    }
}
