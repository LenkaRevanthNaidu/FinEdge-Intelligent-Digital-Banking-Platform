-- What Razorpay owes the bank: payments it collected from customers. The other side of every top-up.
INSERT INTO bank_accounts (id, account_number, customer_id, account_type, status, created_at, updated_at)
VALUES ('00000000-0000-0000-0000-000000000003', 'INTERNAL-RAZORPAY', NULL, 'INTERNAL', 'ACTIVE', now(), now());

ALTER TABLE transactions DROP CONSTRAINT ck_transactions_type;
ALTER TABLE transactions ADD CONSTRAINT ck_transactions_type
    CHECK (type IN ('TRANSFER', 'DEPOSIT', 'LOAN_DISBURSEMENT', 'LOAN_REPAYMENT', 'TOP_UP'));

INSERT INTO permissions (id, code, description) VALUES
    (18, 'PAYMENT_CREATE', 'Add simulated money to own accounts through Razorpay test mode');
INSERT INTO role_permissions (role_id, permission_id) VALUES (1, 18);

-- One attempt to add money. It is PENDING until Razorpay says that the customer paid.
CREATE TABLE payment_orders (
    id                  UUID PRIMARY KEY,
    customer_id         UUID           NOT NULL REFERENCES customers (id),
    account_id          UUID           NOT NULL REFERENCES bank_accounts (id),
    amount              NUMERIC(19, 2) NOT NULL,
    status              VARCHAR(20)    NOT NULL,
    razorpay_order_id   VARCHAR(64)    NOT NULL,
    razorpay_payment_id VARCHAR(64),
    transaction_id      UUID REFERENCES transactions (id),
    created_at          TIMESTAMPTZ    NOT NULL,
    paid_at             TIMESTAMPTZ,
    version             BIGINT         NOT NULL DEFAULT 0,
    CONSTRAINT uk_payment_orders_razorpay_order UNIQUE (razorpay_order_id),
    -- One Razorpay payment can add money only once.
    CONSTRAINT uk_payment_orders_razorpay_payment UNIQUE (razorpay_payment_id),
    CONSTRAINT uk_payment_orders_transaction UNIQUE (transaction_id),
    CONSTRAINT ck_payment_orders_amount CHECK (amount > 0),
    CONSTRAINT ck_payment_orders_status CHECK (status IN ('PENDING', 'PAID')),
    CONSTRAINT ck_payment_orders_paid CHECK (
        (status = 'PAID') = (razorpay_payment_id IS NOT NULL)
        AND (status = 'PAID') = (transaction_id IS NOT NULL)
        AND (status = 'PAID') = (paid_at IS NOT NULL))
);
CREATE INDEX ix_payment_orders_customer ON payment_orders (customer_id, created_at DESC);
