package com.finedge.common.messaging;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.KafkaException;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sends waiting events to Kafka. If the server stops between sending and marking, the event is sent
 * again: delivery is "at least once", and consumers skip repeats with ProcessedEvents.
 */
@Component
class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);
    private static final long LOCK_ID = 7_301_001L;
    private static final int BATCH_SIZE = 100;

    record WaitingEvent(long id, String topic, String messageKey, String payload) {
    }

    private final JdbcClient jdbc;
    private final KafkaTemplate<String, String> kafka;
    private final Clock clock;
    private boolean failing;

    OutboxRelay(JdbcClient jdbc, KafkaTemplate<String, String> kafka, Clock clock) {
        this.jdbc = jdbc;
        this.kafka = kafka;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${finedge.messaging.relay-interval}")
    @Transactional
    public void sendWaiting() {
        // With several servers only one may send at a time, or events could overtake each other.
        if (!jdbc.sql("select pg_try_advisory_xact_lock(?)").param(LOCK_ID).query(Boolean.class).single()) {
            return;
        }
        List<WaitingEvent> waiting = jdbc.sql("""
                select id, topic, message_key, payload from outbox_events
                where published_at is null order by id limit ?""")
                .param(BATCH_SIZE).query(WaitingEvent.class).list();
        if (waiting.isEmpty()) {
            return;
        }
        List<Long> sent = send(waiting);
        if (!sent.isEmpty()) {
            jdbc.sql("update outbox_events set published_at = :now where id in (:ids)")
                    .param("now", OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC))
                    .param("ids", sent).update();
        }
    }

    /** Sends everything first and then waits, which is much faster than waiting after each one. */
    private List<Long> send(List<WaitingEvent> waiting) {
        Map<Long, CompletableFuture<?>> sending = new LinkedHashMap<>();
        List<Long> sent = new ArrayList<>();
        try {
            for (WaitingEvent event : waiting) {
                sending.put(event.id(), kafka.send(event.topic(), event.messageKey(), event.payload()));
            }
        } catch (KafkaException ex) {
            reportFailure(ex);
        }
        sending.forEach((id, result) -> {
            try {
                result.join();
                sent.add(id);
            } catch (CompletionException ex) {
                reportFailure(ex);
            }
        });
        if (sent.size() == waiting.size() && failing) {
            failing = false;
            log.info("Kafka is reachable again, events are being sent");
        }
        return sent;
    }

    /** One line per outage, not one every half second. */
    private void reportFailure(Exception ex) {
        if (!failing) {
            failing = true;
            log.warn("Kafka is not reachable, events stay in the outbox: {}", ex.getMessage());
        }
    }
}
