-- The bank's loan book. It goes down when a loan is paid out and up again with every instalment.
INSERT INTO bank_accounts (id, account_number, customer_id, account_type, status, created_at, updated_at)
VALUES ('00000000-0000-0000-0000-000000000002', 'INTERNAL-LOANS', NULL, 'INTERNAL', 'ACTIVE', now(), now());

ALTER TABLE transactions DROP CONSTRAINT ck_transactions_type;
ALTER TABLE transactions ADD CONSTRAINT ck_transactions_type
    CHECK (type IN ('TRANSFER', 'DEPOSIT', 'LOAN_DISBURSEMENT', 'LOAN_REPAYMENT'));

-- An approved application is the loan itself, so its rate and instalment are fixed here.
CREATE TABLE loan_applications (
    id                          UUID PRIMARY KEY,
    customer_id                 UUID           NOT NULL REFERENCES customers (id),
    account_id                  UUID           NOT NULL REFERENCES bank_accounts (id),   -- receives the money
    loan_type                   VARCHAR(20)    NOT NULL,
    amount                      NUMERIC(19, 2) NOT NULL,
    term_months                 INTEGER        NOT NULL,
    annual_rate                 NUMERIC(5, 2)  NOT NULL,
    monthly_instalment          NUMERIC(19, 2) NOT NULL,
    monthly_income              NUMERIC(19, 2) NOT NULL,   -- declared by the customer, simulated
    status                      VARCHAR(20)    NOT NULL,
    submitted_at                TIMESTAMPTZ    NOT NULL,
    decided_by                  UUID REFERENCES users (id),
    decided_at                  TIMESTAMPTZ,
    rejection_reason            VARCHAR(300),
    disbursement_transaction_id UUID REFERENCES transactions (id),
    version                     BIGINT         NOT NULL DEFAULT 0,
    CONSTRAINT ck_loan_applications_type CHECK (loan_type IN ('PERSONAL', 'EDUCATION', 'HOME')),
    CONSTRAINT ck_loan_applications_status CHECK (status IN ('PENDING', 'REJECTED', 'ACTIVE', 'CLOSED')),
    CONSTRAINT ck_loan_applications_numbers
        CHECK (amount > 0 AND term_months > 0 AND annual_rate > 0 AND monthly_instalment > 0 AND monthly_income > 0),
    CONSTRAINT ck_loan_applications_decision
        CHECK ((status = 'PENDING') = (decided_by IS NULL) AND (status = 'PENDING') = (decided_at IS NULL)),
    CONSTRAINT ck_loan_applications_reason CHECK ((status = 'REJECTED') = (rejection_reason IS NOT NULL))
);
CREATE INDEX ix_loan_applications_customer ON loan_applications (customer_id, submitted_at);
CREATE INDEX ix_loan_applications_status ON loan_applications (status, submitted_at);
CREATE UNIQUE INDEX uk_loan_applications_one_pending ON loan_applications (customer_id) WHERE status = 'PENDING';

CREATE TABLE loan_repayments (
    id                UUID PRIMARY KEY,
    loan_id           UUID           NOT NULL REFERENCES loan_applications (id),
    instalment_number INTEGER        NOT NULL,
    due_date          DATE           NOT NULL,
    principal         NUMERIC(19, 2) NOT NULL,
    interest          NUMERIC(19, 2) NOT NULL,
    amount            NUMERIC(19, 2) NOT NULL,
    balance_after     NUMERIC(19, 2) NOT NULL,   -- principal still owed after this instalment
    paid_at           TIMESTAMPTZ,
    transaction_id    UUID REFERENCES transactions (id),
    CONSTRAINT uk_loan_repayments_number UNIQUE (loan_id, instalment_number),
    CONSTRAINT uk_loan_repayments_transaction UNIQUE (transaction_id),
    CONSTRAINT ck_loan_repayments_amount
        CHECK (amount = principal + interest AND principal >= 0 AND interest >= 0 AND balance_after >= 0),
    CONSTRAINT ck_loan_repayments_paid CHECK ((paid_at IS NULL) = (transaction_id IS NULL))
);
