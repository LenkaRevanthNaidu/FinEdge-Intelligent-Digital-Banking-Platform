-- Events are saved here in the same transaction as the business change, then sent to Kafka.
CREATE TABLE outbox_events (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    event_id     UUID         NOT NULL,
    topic        VARCHAR(100) NOT NULL,
    message_key  VARCHAR(64)  NOT NULL,   -- events with one key stay in order
    payload      TEXT         NOT NULL,
    created_at   TIMESTAMPTZ  NOT NULL,
    published_at TIMESTAMPTZ,
    CONSTRAINT uk_outbox_events_event UNIQUE (event_id)
);
-- Small, because it holds only the events that still wait.
CREATE INDEX ix_outbox_events_waiting ON outbox_events (id) WHERE published_at IS NULL;

-- Kafka may deliver an event twice. Each consumer group remembers what it has handled.
CREATE TABLE processed_events (
    consumer     VARCHAR(60) NOT NULL,
    event_id     UUID        NOT NULL,
    processed_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (consumer, event_id)
);
