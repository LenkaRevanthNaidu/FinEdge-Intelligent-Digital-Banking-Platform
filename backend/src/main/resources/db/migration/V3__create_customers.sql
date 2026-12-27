CREATE TABLE customers (
    id            UUID PRIMARY KEY,
    user_id       UUID         NOT NULL REFERENCES users (id),
    first_name    VARCHAR(80)  NOT NULL,
    last_name     VARCHAR(80)  NOT NULL,
    phone         VARCHAR(20)  NOT NULL,
    date_of_birth DATE         NOT NULL,
    kyc_status    VARCHAR(20)  NOT NULL,
    version       BIGINT       NOT NULL DEFAULT 0,
    created_at    TIMESTAMPTZ  NOT NULL,
    updated_at    TIMESTAMPTZ  NOT NULL,
    CONSTRAINT uk_customers_user UNIQUE (user_id),
    CONSTRAINT ck_customers_kyc_status
        CHECK (kyc_status IN ('NOT_SUBMITTED', 'PENDING_REVIEW', 'VERIFIED', 'REJECTED'))
);
CREATE INDEX ix_customers_kyc_status ON customers (kyc_status);
