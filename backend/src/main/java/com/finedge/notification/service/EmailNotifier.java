package com.finedge.notification.service;

import com.finedge.auth.api.UserEmails;
import com.finedge.common.messaging.EventEnvelope;
import com.finedge.common.messaging.ProcessedEvents;
import java.time.Clock;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

/** Sends the mails of an event, each one once. An exception makes Kafka deliver the event again later. */
@Service
public class EmailNotifier {

    public static final String CONSUMER = "finedge-emails";

    private static final Logger log = LoggerFactory.getLogger(EmailNotifier.class);

    private final MailProperties properties;
    private final EmailComposer composer;
    private final UserEmails emails;
    private final ProcessedEvents processed;
    private final EmailSender sender;
    private final TransactionOperations transaction;
    private final Clock clock;

    EmailNotifier(MailProperties properties, EmailComposer composer, UserEmails emails, ProcessedEvents processed,
                  EmailSender sender, TransactionOperations transaction, Clock clock) {
        this.properties = properties;
        this.composer = composer;
        this.emails = emails;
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

    private void deliver(EventEnvelope event, EmailMessage message) {
        Optional<String> address = emails.emailOf(message.userId());
        if (address.isEmpty()) {
            return;
        }
        if (!properties.mayReceive(address.get())) {
            log.info("No mail for user {}: the address is not in MAIL_ALLOWED_RECIPIENTS", message.userId());
            return;
        }
        // Each mail has its own mark and its own transaction. If the second mail of a transfer fails, the
        // retry does not repeat the first one. A failed send rolls its mark back.
        transaction.executeWithoutResult(status -> {
            if (processed.markFirstTime(CONSUMER + "-" + message.part(), event.id())) {
                sender.send(address.get(), message);
            }
        });
    }
}
