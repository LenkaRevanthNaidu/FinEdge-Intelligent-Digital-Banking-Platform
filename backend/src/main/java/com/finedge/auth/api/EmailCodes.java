package com.finedge.auth.api;

import java.util.Optional;
import java.util.UUID;

/**
 * Makes the code of a confirmation mail at the moment the mail is sent. So the code never travels
 * through the outbox or Kafka, where it would stay readable for days.
 */
public interface EmailCodes {

    /** Empty when no code is needed any more. Call it in the transaction that sends the mail. */
    Optional<String> newCode(UUID confirmationId);
}
