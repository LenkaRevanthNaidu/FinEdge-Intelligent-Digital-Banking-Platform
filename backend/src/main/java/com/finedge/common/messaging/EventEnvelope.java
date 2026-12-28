package com.finedge.common.messaging;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.UUID;

/** What a Kafka message looks like. The type is the event's class name, such as "TransferCompleted". */
public record EventEnvelope(UUID id, String type, Instant occurredAt, JsonNode data) {
}
