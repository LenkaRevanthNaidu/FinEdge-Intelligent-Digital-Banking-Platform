CREATE SEQUENCE account_number_seq;

CREATE TABLE bank_accounts (
    id             UUID PRIMARY KEY,
    account_number VARCHAR(20)    NOT NULL,
    customer_id    UUID REFERENCES customers (id),   -- null only for the bank's own accounts
    account_type   VARCHAR(20)    NOT NULL,
    status         VARCHAR(20)    NOT NULL,
    balance        NUMERIC(19, 2) NOT NULL DEFAULT 0,
    version        BIGINT         NOT NULL DEFAULT 0,
    created_at     TIMESTAMPTZ    NOT NULL,
    updated_at     TIMESTAMPTZ    NOT NULL,
    CONSTRAINT uk_bank_accounts_number UNIQUE (account_number),
    -- One savings and one current account per customer. Also serves lookups by customer.
    CONSTRAINT uk_bank_accounts_customer_type UNIQUE (customer_id, account_type),
    CONSTRAINT ck_bank_accounts_type CHECK (account_type IN ('SAVINGS', 'CURRENT', 'INTERNAL')),
    CONSTRAINT ck_bank_accounts_status CHECK (status IN ('ACTIVE', 'FROZEN')),
    CONSTRAINT ck_bank_accounts_owner CHECK ((account_type = 'INTERNAL') = (customer_id IS NULL)),
    -- The last line of defence: even a bug in Java cannot overdraw a customer.
    CONSTRAINT ck_bank_accounts_no_overdraft CHECK (balance >= 0 OR account_type = 'INTERNAL')
);

-- The bank's cash drawer. Double entry needs a second side when a customer pays in cash.
INSERT INTO bank_accounts (id, account_number, customer_id, account_type, status, created_at, updated_at)
VALUES ('00000000-0000-0000-0000-000000000001', 'INTERNAL-CASH', NULL, 'INTERNAL', 'ACTIVE', now(), now());

INSERT INTO permissions (id, code, description) VALUES
    (15, 'ACCOUNT_OPEN',   'Open own bank accounts'),
    (16, 'ACCOUNT_FREEZE', 'Freeze and unfreeze accounts of assigned customers'),
    (17, 'CASH_DEPOSIT',   'Record simulated cash deposits for assigned customers');
INSERT INTO role_permissions (role_id, permission_id) VALUES (1, 15), (2, 16), (2, 17);
