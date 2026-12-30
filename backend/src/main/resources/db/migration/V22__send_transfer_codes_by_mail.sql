-- A code that goes by mail is made when the mail is sent, so the hash is empty until then.
ALTER TABLE transfer_otps ALTER COLUMN code_hash DROP NOT NULL;
