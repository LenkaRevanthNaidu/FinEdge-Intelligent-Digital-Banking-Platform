-- Two more accounts of the bank itself. Interest for customers is a cost, late fees are an income.
INSERT INTO bank_accounts (id, account_number, customer_id, account_type, status, created_at, updated_at) VALUES
    ('00000000-0000-0000-0000-000000000004', 'INTERNAL-INTEREST', NULL, 'INTERNAL', 'ACTIVE', now(), now()),
    ('00000000-0000-0000-0000-000000000005', 'INTERNAL-FEES', NULL, 'INTERNAL', 'ACTIVE', now(), now());

ALTER TABLE transactions DROP CONSTRAINT ck_transactions_type;
ALTER TABLE transactions ADD CONSTRAINT ck_transactions_type
    CHECK (type IN ('TRANSFER', 'DEPOSIT', 'LOAN_DISBURSEMENT', 'LOAN_REPAYMENT', 'TOP_UP', 'INTEREST', 'LATE_FEE'));

INSERT INTO permissions (id, code, description) VALUES
    (19, 'DAY_END_RUN', 'Close bank days: interest, instalment collection and late fees');
INSERT INTO role_permissions (role_id, permission_id) VALUES (5, 19);

-- One row for every finished bank day. The primary key means that a day can be closed only once.
CREATE TABLE bank_days (
    business_date         DATE PRIMARY KEY,
    closed_at             TIMESTAMPTZ    NOT NULL,
    closed_by             UUID REFERENCES users (id),   -- null when the job ran by itself
    interest_accrued      NUMERIC(19, 2) NOT NULL,
    interest_paid         NUMERIC(19, 2) NOT NULL,
    instalments_collected INTEGER        NOT NULL,
    amount_collected      NUMERIC(19, 2) NOT NULL,
    instalments_overdue   INTEGER        NOT NULL,      -- became overdue on this day
    late_fees_charged     NUMERIC(19, 2) NOT NULL,
    failures              INTEGER        NOT NULL
);

-- Interest earned on one day. It is added up here and paid at the end of the month.
CREATE TABLE interest_accruals (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    account_id      UUID           NOT NULL REFERENCES bank_accounts (id),
    business_date   DATE           NOT NULL,
    closing_balance NUMERIC(19, 2) NOT NULL,
    annual_rate     NUMERIC(5, 2)  NOT NULL,
    amount          NUMERIC(19, 6) NOT NULL,            -- parts of a paisa, rounded only when it is paid
    transaction_id  UUID REFERENCES transactions (id),  -- null until it is paid
    CONSTRAINT uk_interest_accruals_day UNIQUE (account_id, business_date),
    CONSTRAINT ck_interest_accruals_amount CHECK (amount >= 0)
);
CREATE INDEX ix_interest_accruals_date ON interest_accruals (business_date);

ALTER TABLE loan_repayments
    ADD COLUMN overdue_since DATE,
    ADD COLUMN late_fee      NUMERIC(19, 2) NOT NULL DEFAULT 0,
    ADD CONSTRAINT ck_loan_repayments_late_fee CHECK (late_fee >= 0 AND (late_fee = 0 OR overdue_since IS NOT NULL));
-- The job asks every day for unpaid instalments up to a date.
CREATE INDEX ix_loan_repayments_unpaid ON loan_repayments (due_date) WHERE paid_at IS NULL;

-- A late fee changes what has to be paid, and the amount of a Razorpay order cannot change. So there is
-- one order for each instalment and amount.
ALTER TABLE payment_orders
    DROP CONSTRAINT uk_payment_orders_instalment,
    ADD CONSTRAINT uk_payment_orders_instalment UNIQUE (loan_id, instalment_number, amount);
