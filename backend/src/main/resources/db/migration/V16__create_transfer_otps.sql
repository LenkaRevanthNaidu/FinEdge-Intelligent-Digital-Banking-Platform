-- One row per code sent. A new code replaces the older ones of the same transfer: only the newest counts.
-- The transfer's details are stored too, so a code for one transfer cannot approve a different one.
CREATE TABLE transfer_otps (
    id              UUID PRIMARY KEY,
    user_id         UUID           NOT NULL REFERENCES users (id),
    idempotency_key VARCHAR(64)    NOT NULL,   -- of the transfer that waits for this code
    from_account_id UUID           NOT NULL REFERENCES bank_accounts (id),
    to_account_id   UUID           NOT NULL REFERENCES bank_accounts (id),
    amount          NUMERIC(19, 2) NOT NULL,
    code_hash       VARCHAR(100)   NOT NULL,   -- BCrypt, the code itself is never stored
    failed_attempts INTEGER        NOT NULL,
    created_at      TIMESTAMPTZ    NOT NULL,
    expires_at      TIMESTAMPTZ    NOT NULL,
    used_at         TIMESTAMPTZ
);
CREATE INDEX ix_transfer_otps_transfer ON transfer_otps (user_id, idempotency_key, created_at DESC);
CREATE INDEX ix_transfer_otps_account ON transfer_otps (from_account_id, created_at);
