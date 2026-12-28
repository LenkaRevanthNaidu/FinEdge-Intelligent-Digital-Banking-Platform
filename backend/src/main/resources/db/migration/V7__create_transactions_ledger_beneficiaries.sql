CREATE TABLE beneficiaries (
    id          UUID PRIMARY KEY,
    customer_id UUID        NOT NULL REFERENCES customers (id),
    account_id  UUID        NOT NULL REFERENCES bank_accounts (id),
    nickname    VARCHAR(60) NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL,
    CONSTRAINT uk_beneficiaries_customer_account UNIQUE (customer_id, account_id)
);

-- One business event. The money itself is in ledger_entries.
CREATE TABLE transactions (
    id              UUID PRIMARY KEY,
    type            VARCHAR(20) NOT NULL,
    initiated_by    UUID        NOT NULL REFERENCES users (id),
    idempotency_key VARCHAR(64) NOT NULL,
    description     VARCHAR(140),
    created_at      TIMESTAMPTZ NOT NULL,
    CONSTRAINT ck_transactions_type CHECK (type IN ('TRANSFER', 'DEPOSIT')),
    -- A repeated request cannot create a second transaction.
    CONSTRAINT uk_transactions_idempotency UNIQUE (initiated_by, idempotency_key)
);

CREATE TABLE ledger_entries (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    transaction_id UUID           NOT NULL REFERENCES transactions (id),
    account_id     UUID           NOT NULL REFERENCES bank_accounts (id),
    direction      VARCHAR(6)     NOT NULL,
    amount         NUMERIC(19, 2) NOT NULL,
    balance_after  NUMERIC(19, 2) NOT NULL,
    created_at     TIMESTAMPTZ    NOT NULL,
    CONSTRAINT ck_ledger_entries_direction CHECK (direction IN ('DEBIT', 'CREDIT')),
    CONSTRAINT ck_ledger_entries_amount CHECK (amount > 0)
);
CREATE INDEX ix_ledger_entries_transaction ON ledger_entries (transaction_id);
CREATE INDEX ix_ledger_entries_account ON ledger_entries (account_id, id DESC);

-- History is append-only. A mistake is corrected with a new, opposite transaction.
CREATE FUNCTION refuse_ledger_change() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION '% rows cannot be changed or deleted', TG_TABLE_NAME;
END $$;
CREATE TRIGGER trg_transactions_append_only BEFORE UPDATE OR DELETE ON transactions
    FOR EACH ROW EXECUTE FUNCTION refuse_ledger_change();
CREATE TRIGGER trg_ledger_entries_append_only BEFORE UPDATE OR DELETE ON ledger_entries
    FOR EACH ROW EXECUTE FUNCTION refuse_ledger_change();

-- Checked at COMMIT (deferred), because after the first of two entries the sum is never zero yet.
CREATE FUNCTION require_balanced_transaction() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF (SELECT sum(CASE direction WHEN 'CREDIT' THEN amount ELSE -amount END)
        FROM ledger_entries WHERE transaction_id = NEW.transaction_id) <> 0 THEN
        RAISE EXCEPTION 'Transaction % is not balanced', NEW.transaction_id;
    END IF;
    RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER trg_ledger_entries_balanced AFTER INSERT ON ledger_entries
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION require_balanced_transaction();
