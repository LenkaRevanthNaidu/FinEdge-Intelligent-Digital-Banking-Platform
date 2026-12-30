-- Empty until the owner has typed a code that was sent to the address. Existing users start unconfirmed.
ALTER TABLE users ADD COLUMN email_confirmed_at TIMESTAMPTZ;

-- One row per request for a code. Only the newest one of a user counts.
CREATE TABLE email_confirmations (
    id              UUID PRIMARY KEY,
    user_id         UUID        NOT NULL REFERENCES users (id),
    requested_at    TIMESTAMPTZ NOT NULL,
    code_hash       VARCHAR(100),           -- BCrypt. Empty until the mail is sent
    expires_at      TIMESTAMPTZ,
    failed_attempts INTEGER     NOT NULL
);
CREATE INDEX ix_email_confirmations_user ON email_confirmations (user_id, requested_at DESC);
CREATE INDEX ix_email_confirmations_requested ON email_confirmations (requested_at);
