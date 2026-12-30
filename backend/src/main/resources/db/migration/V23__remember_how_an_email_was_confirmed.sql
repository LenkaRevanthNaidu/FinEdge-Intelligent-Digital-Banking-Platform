-- A code on the screen or in the test inbox does not prove that the address belongs to the customer.
-- Only MAIL, a code that came through a real mail server, allows real mails.
ALTER TABLE users ADD COLUMN email_confirmed_by VARCHAR(20);
-- Nobody wrote down how the older ones were confirmed, so they count as confirmed in the test inbox only.
UPDATE users SET email_confirmed_by = 'TEST_INBOX' WHERE email_confirmed_at IS NOT NULL;
ALTER TABLE users ADD CONSTRAINT ck_users_email_confirmed
    CHECK ((email_confirmed_at IS NULL) = (email_confirmed_by IS NULL)
        AND email_confirmed_by IN ('MAIL', 'TEST_INBOX', 'SCREEN'));

-- Empty until the code is made.
ALTER TABLE email_confirmations ADD COLUMN channel VARCHAR(20);
ALTER TABLE email_confirmations ADD CONSTRAINT ck_email_confirmations_channel
    CHECK (channel IN ('MAIL', 'TEST_INBOX', 'SCREEN'));
UPDATE email_confirmations SET channel = 'TEST_INBOX' WHERE code_hash IS NOT NULL;
