package com.finedge.notification.service;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * A mail that is written only when it is really sent. That matters for codes and links: they are made in
 * the same transaction, so a mail that fails leaves no valid code behind. userId is null when the mail goes
 * to the bank's own inbox.
 */
record EmailDraft(String part, UUID userId, boolean needsConfirmedAddress, Supplier<Optional<EmailMessage>> message) {

    static EmailDraft toTheBank(EmailMessage message) {
        return new EmailDraft(message.part(), null, false, () -> Optional.of(message));
    }

    boolean isForTheBank() {
        return userId == null;
    }

    static EmailDraft of(EmailMessage message) {
        return new EmailDraft(message.part(), message.userId(), true, () -> Optional.of(message));
    }
}
