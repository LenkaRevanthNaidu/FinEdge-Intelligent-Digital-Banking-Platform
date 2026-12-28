package com.finedge.common.messaging;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Makes a consumer idempotent: an event that Kafka delivers twice has its effect once. */
@Component
public class ProcessedEvents {

    private final JdbcClient jdbc;
    private final Clock clock;

    ProcessedEvents(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /**
     * True the first time. It must share the transaction of the work itself: if the work fails, the
     * mark is undone too and the retry starts fresh.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean markFirstTime(String consumer, UUID eventId) {
        return jdbc.sql("""
                insert into processed_events (consumer, event_id, processed_at) values (?, ?, ?)
                on conflict do nothing""")
                .params(consumer, eventId, OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC))
                .update() == 1;
    }
}
