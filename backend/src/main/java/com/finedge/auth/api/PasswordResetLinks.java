package com.finedge.auth.api;

import java.util.Optional;
import java.util.UUID;

/** Makes the link of a reset mail at the moment the mail is sent, for the same reason as EmailCodes. */
public interface PasswordResetLinks {

    /** Empty when the link was already made or used. Call it in the transaction that sends the mail. */
    Optional<String> newLink(UUID resetId);
}
