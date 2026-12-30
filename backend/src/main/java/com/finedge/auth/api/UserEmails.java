package com.finedge.auth.api;

import java.util.Optional;
import java.util.UUID;

/** Asked when a mail is sent, so that no event has to carry an email address through Kafka. */
public interface UserEmails {

    Optional<String> emailOf(UUID userId);
}
