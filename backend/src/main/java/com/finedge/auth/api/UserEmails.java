package com.finedge.auth.api;

import java.util.Optional;
import java.util.UUID;

/** Asked when a mail is sent, so that no event has to carry an email address through Kafka. */
public interface UserEmails {

    Optional<Address> addressOf(UUID userId);

    /** confirmed: the user has typed a code that was sent there. Until then it may belong to somebody else. */
    record Address(String email, boolean confirmed) {
    }
}
