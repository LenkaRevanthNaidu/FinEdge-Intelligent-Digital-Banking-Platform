-- The bank employee who looks after this customer. Null until an administrator assigns one.
ALTER TABLE customers ADD COLUMN assigned_employee_id UUID REFERENCES users (id);
CREATE INDEX ix_customers_assigned_employee ON customers (assigned_employee_id);

-- One row per attempt, so a rejection and the later approval both stay on record.
CREATE TABLE kyc_submissions (
    id               UUID PRIMARY KEY,
    customer_id      UUID         NOT NULL REFERENCES customers (id),
    id_type          VARCHAR(20)  NOT NULL,
    id_number        VARCHAR(30)  NOT NULL,   -- simulated data only
    address          VARCHAR(300) NOT NULL,
    status           VARCHAR(20)  NOT NULL,
    submitted_at     TIMESTAMPTZ  NOT NULL,
    reviewed_by      UUID REFERENCES users (id),
    reviewed_at      TIMESTAMPTZ,
    rejection_reason VARCHAR(300),
    version          BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT ck_kyc_submissions_id_type CHECK (id_type IN ('PASSPORT', 'NATIONAL_ID', 'DRIVING_LICENCE')),
    CONSTRAINT ck_kyc_submissions_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    CONSTRAINT ck_kyc_submissions_review
        CHECK ((status = 'PENDING') = (reviewed_by IS NULL) AND (status = 'PENDING') = (reviewed_at IS NULL)),
    CONSTRAINT ck_kyc_submissions_reason CHECK ((status = 'REJECTED') = (rejection_reason IS NOT NULL))
);
CREATE INDEX ix_kyc_submissions_customer ON kyc_submissions (customer_id, submitted_at);
-- A partial unique index: at most one submission per customer can be waiting for review.
CREATE UNIQUE INDEX uk_kyc_submissions_one_pending ON kyc_submissions (customer_id) WHERE status = 'PENDING';

CREATE TABLE kyc_documents (
    id            UUID PRIMARY KEY,
    submission_id UUID         NOT NULL REFERENCES kyc_submissions (id),
    document_type VARCHAR(20)  NOT NULL,
    file_name     VARCHAR(150) NOT NULL,   -- the customer's name for it, shown but never used as a path
    content_type  VARCHAR(50)  NOT NULL,
    size_bytes    BIGINT       NOT NULL,
    storage_key   VARCHAR(100) NOT NULL,   -- where the file is; the file itself is not in the database
    created_at    TIMESTAMPTZ  NOT NULL,
    CONSTRAINT uk_kyc_documents_type UNIQUE (submission_id, document_type),
    CONSTRAINT uk_kyc_documents_key UNIQUE (storage_key),
    CONSTRAINT ck_kyc_documents_type CHECK (document_type IN ('IDENTITY_PROOF', 'ADDRESS_PROOF')),
    CONSTRAINT ck_kyc_documents_size CHECK (size_bytes > 0)
);

INSERT INTO permissions (id, code, description) VALUES
    (14, 'CUSTOMER_ASSIGN', 'Assign customers to bank employees');
INSERT INTO role_permissions (role_id, permission_id) VALUES (5, 14);
