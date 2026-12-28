-- A reversal is a new transaction that points to the transfer. The transfer itself never changes.
-- A transfer can have several reversals, because the receiver may only have a part of the money left.
ALTER TABLE transactions
    ADD COLUMN reverses_transaction_id UUID REFERENCES transactions (id),
    DROP CONSTRAINT ck_transactions_type,
    ADD CONSTRAINT ck_transactions_type CHECK (type IN ('TRANSFER', 'DEPOSIT', 'LOAN_DISBURSEMENT', 'LOAN_REPAYMENT',
        'TOP_UP', 'INTEREST', 'LATE_FEE', 'REVERSAL')),
    ADD CONSTRAINT ck_transactions_reversal CHECK ((type = 'REVERSAL') = (reverses_transaction_id IS NOT NULL));
CREATE INDEX ix_transactions_reverses ON transactions (reverses_transaction_id)
    WHERE reverses_transaction_id IS NOT NULL;

INSERT INTO permissions (id, code, description) VALUES
    (20, 'TRANSFER_REVERSE', 'Return wrong transfers of assigned customers');
INSERT INTO role_permissions (role_id, permission_id) VALUES (2, 20);
