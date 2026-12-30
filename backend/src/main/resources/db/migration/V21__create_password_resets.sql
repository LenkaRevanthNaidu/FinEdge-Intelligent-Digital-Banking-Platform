-- One row per request for a reset link. The link's token is made when the mail is sent.
CREATE TABLE password_resets (
    id           UUID PRIMARY KEY,
    user_id      UUID        NOT NULL REFERENCES users (id),
    requested_at TIMESTAMPTZ NOT NULL,
    token_hash   VARCHAR(64),            -- SHA-256, enough for 256 random bits
    expires_at   TIMESTAMPTZ,
    used_at      TIMESTAMPTZ,            -- also set when another link of the same user was used
    CONSTRAINT uk_password_resets_token UNIQUE (token_hash)
);
CREATE INDEX ix_password_resets_user ON password_resets (user_id, requested_at);
