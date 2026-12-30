package com.finedge.auth.api;

import java.util.Optional;
import java.util.UUID;

/** Asked when a mail is sent, so that no event has to carry an email address through Kafka. */
public interface UserEmails {

    Optional<Address> addressOf(UUID userId);

    /**
     * confirmed: the user typed a code that came by mail, so the address may get mails. With a real mail server,
     * a code from the test inbox or from the screen does not count, because it may belong to somebody else.
     */
    record Address(String email, boolean confirmed) {
    }
}
