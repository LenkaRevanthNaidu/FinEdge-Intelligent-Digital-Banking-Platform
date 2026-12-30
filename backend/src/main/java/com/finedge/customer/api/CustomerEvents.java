package com.finedge.customer.api;

import java.util.UUID;

/** Kafka events of this module. Add fields if needed, but do not rename or remove any. */
public interface CustomerEvents {

    String TOPIC = "finedge.customers";

    /** Without the identity number and the documents. Whoever needs them asks the backend and is checked there. */
    record KycSubmitted(UUID submissionId, UUID customerUserId) {
    }
}
