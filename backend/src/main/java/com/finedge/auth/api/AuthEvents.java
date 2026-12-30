package com.finedge.auth.api;

import java.util.UUID;

/** Kafka events of this module. Other modules read them, so add fields but do not rename or remove any. */
public interface AuthEvents {

    String TOPIC = "finedge.auth";

    /** Only after a login with the password, not each time an access token is renewed. */
    record CustomerLoggedIn(UUID userId) {
    }

    record EmailConfirmationRequested(UUID userId, UUID confirmationId) {
    }

    record PasswordResetRequested(UUID userId, UUID resetId) {
    }

    record PasswordChanged(UUID userId) {
    }
}
