package com.finedge.notification.service;

import com.finedge.auth.api.UserEmails;
import com.finedge.auth.api.UserEmails.Address;
import com.finedge.common.mail.MailProperties;
import com.finedge.common.messaging.EventEnvelope;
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
        for (EmailDraft draft : composer.compose(event)) {
            try {
                deliver(event, draft);
            } catch (MailException ex) {
                failure = ex;   // the other person's mail may still work
            }
        }
        if (failure != null) {
            throw failure;
        }
    }

    private void deliver(EventEnvelope event, EmailDraft draft) {
        Optional<String> address = draft.isForTheBank()
                ? Optional.of(properties.bankInbox()).filter(inbox -> !inbox.isEmpty()) : customerAddress(draft);
        if (address.isEmpty()) {
            return;
        }
        if (!properties.canReach(address.get())) {
            log.info("No {} mail: the address is reserved for examples and tests", draft.part());
            return;
        }
        // Each mail has its own mark and its own transaction. If the second mail of a transfer fails, the
        // retry does not repeat the first one. A failed send rolls its mark back.
        transaction.executeWithoutResult(status -> {
            if (processed.markFirstTime(CONSUMER + "-" + draft.part(), event.id())) {
                draft.message().get().ifPresent(message -> sender.send(address.get(), message));
            }
        });
    }

    private Optional<String> customerAddress(EmailDraft draft) {
        Optional<Address> address = emails.addressOf(draft.userId());
        if (address.isPresent() && draft.needsConfirmedAddress() && !address.get().confirmed()
                && !properties.testInbox()) {
            log.info("No mail for user {}: the email address is not confirmed", draft.userId());
            return Optional.empty();
        }
        return address.map(Address::email);
    }
}
