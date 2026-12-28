package com.finedge.common.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The transactional outbox. A database and Kafka cannot commit together, so the event is first saved
 * next to the business change. OutboxRelay sends it afterwards, even if Kafka was down meanwhile.
 */
@Component
public class EventOutbox {

    private final JdbcClient jdbc;
    private final ObjectMapper json;
    private final Clock clock;

    EventOutbox(JdbcClient jdbc, ObjectMapper json, Clock clock) {
        this.jdbc = jdbc;
        this.json = json;
        this.clock = clock;
    }

    /** MANDATORY: an event without the change it describes, or the other way round, must be impossible. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void add(String topic, UUID key, Object event) {
        EventEnvelope envelope = new EventEnvelope(UUID.randomUUID(), event.getClass().getSimpleName(),
                clock.instant(), json.valueToTree(event));
        jdbc.sql("""
                insert into outbox_events (event_id, topic, message_key, payload, created_at)
                values (?, ?, ?, ?, ?)""")
                .params(envelope.id(), topic, key.toString(), write(envelope),
                        OffsetDateTime.ofInstant(envelope.occurredAt(), ZoneOffset.UTC))
                .update();
    }

    private String write(EventEnvelope envelope) {
        try {
            return json.writeValueAsString(envelope);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Cannot write event " + envelope.type(), ex);
        }
    }
}
