package com.finedge.notification.service;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * A mail that is written only when it is really sent. That matters for codes and links: they are made in
 * the same transaction, so a mail that fails leaves no valid code behind.
 */
record EmailDraft(String part, UUID userId, boolean needsConfirmedAddress, Supplier<Optional<EmailMessage>> message) {

    static EmailDraft of(EmailMessage message) {
        return new EmailDraft(message.part(), message.userId(), true, () -> Optional.of(message));
    }
}
