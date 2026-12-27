CREATE TABLE audit_logs (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    actor_user_id UUID REFERENCES users (id),   -- null when the system or an unknown visitor acted
    action        VARCHAR(60) NOT NULL,
    entity_type   VARCHAR(40) NOT NULL,
    entity_id     VARCHAR(64),
    details       JSONB       NOT NULL DEFAULT '{}'::jsonb,
    created_at    TIMESTAMPTZ NOT NULL
);
CREATE INDEX ix_audit_logs_actor ON audit_logs (actor_user_id, created_at);
CREATE INDEX ix_audit_logs_entity ON audit_logs (entity_type, entity_id, created_at);
