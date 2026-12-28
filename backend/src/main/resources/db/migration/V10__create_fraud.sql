CREATE TABLE fraud_alerts (
    id             UUID PRIMARY KEY,
    transaction_id UUID           NOT NULL REFERENCES transactions (id),
    account_id     UUID           NOT NULL REFERENCES bank_accounts (id),
    customer_id    UUID           NOT NULL REFERENCES customers (id),
    amount         NUMERIC(19, 2) NOT NULL,
    risk_score     INTEGER        NOT NULL,
    severity       VARCHAR(10)    NOT NULL,
    reasons        JSONB          NOT NULL,   -- the rules that matched
    status         VARCHAR(20)    NOT NULL,
    created_at     TIMESTAMPTZ    NOT NULL,
    version        BIGINT         NOT NULL DEFAULT 0,
    CONSTRAINT uk_fraud_alerts_transaction UNIQUE (transaction_id),
    CONSTRAINT ck_fraud_alerts_score CHECK (risk_score BETWEEN 0 AND 100),
    CONSTRAINT ck_fraud_alerts_severity CHECK (severity IN ('MEDIUM', 'HIGH')),
    CONSTRAINT ck_fraud_alerts_status CHECK (status IN ('OPEN', 'INVESTIGATING', 'CONFIRMED_FRAUD', 'FALSE_POSITIVE'))
);
CREATE INDEX ix_fraud_alerts_status ON fraud_alerts (status, risk_score DESC, created_at);
CREATE INDEX ix_fraud_alerts_account ON fraud_alerts (account_id);

CREATE TABLE fraud_investigations (
    id             UUID PRIMARY KEY,
    alert_id       UUID        NOT NULL REFERENCES fraud_alerts (id),
    analyst_id     UUID        NOT NULL REFERENCES users (id),
    froze_account  BOOLEAN     NOT NULL DEFAULT FALSE,
    notes          VARCHAR(1000),
    started_at     TIMESTAMPTZ NOT NULL,
    closed_at      TIMESTAMPTZ,
    CONSTRAINT uk_fraud_investigations_alert UNIQUE (alert_id),
    CONSTRAINT ck_fraud_investigations_closed CHECK ((closed_at IS NULL) = (notes IS NULL))
);
CREATE INDEX ix_fraud_investigations_analyst ON fraud_investigations (analyst_id);
