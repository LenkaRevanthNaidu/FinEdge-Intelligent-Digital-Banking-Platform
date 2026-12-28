-- A payment order can now also pay one loan instalment. Then account_id is the account the loan was paid
-- into: it receives the money if the instalment was paid in another way in the meantime.
ALTER TABLE payment_orders
    ADD COLUMN loan_id           UUID REFERENCES loan_applications (id),
    ADD COLUMN instalment_number INTEGER,
    ADD COLUMN outcome           VARCHAR(20);
UPDATE payment_orders SET outcome = 'ACCOUNT_CREDITED' WHERE status = 'PAID';
ALTER TABLE payment_orders
    -- One order for each instalment, used again after an unfinished attempt. Razorpay accepts one payment for it.
    ADD CONSTRAINT uk_payment_orders_instalment UNIQUE (loan_id, instalment_number),
    ADD CONSTRAINT ck_payment_orders_instalment CHECK ((loan_id IS NULL) = (instalment_number IS NULL)),
    ADD CONSTRAINT ck_payment_orders_outcome CHECK (
        (status = 'PAID') = (outcome IS NOT NULL)
        AND (outcome IS NULL OR outcome IN ('ACCOUNT_CREDITED', 'INSTALMENT_PAID')));
