CREATE TABLE users (
    id                    UUID PRIMARY KEY,
    email                 VARCHAR(254) NOT NULL,
    password_hash         VARCHAR(100) NOT NULL,
    status                VARCHAR(20)  NOT NULL,
    failed_login_attempts INTEGER      NOT NULL DEFAULT 0,
    locked_until          TIMESTAMPTZ,
    version               BIGINT       NOT NULL DEFAULT 0,
    created_at            TIMESTAMPTZ  NOT NULL,
    updated_at            TIMESTAMPTZ  NOT NULL,
    CONSTRAINT uk_users_email UNIQUE (email),
    CONSTRAINT ck_users_email_lowercase CHECK (email = lower(email)),
    CONSTRAINT ck_users_status CHECK (status IN ('ACTIVE', 'DISABLED')),
    CONSTRAINT ck_users_failed_logins CHECK (failed_login_attempts >= 0)
);

CREATE TABLE roles (
    id   SMALLINT PRIMARY KEY,
    name VARCHAR(30) NOT NULL,
    CONSTRAINT uk_roles_name UNIQUE (name)
);

CREATE TABLE permissions (
    id          SMALLINT PRIMARY KEY,
    code        VARCHAR(50)  NOT NULL,
    description VARCHAR(200) NOT NULL,
    CONSTRAINT uk_permissions_code UNIQUE (code)
);

CREATE TABLE user_roles (
    user_id UUID     NOT NULL REFERENCES users (id),
    role_id SMALLINT NOT NULL REFERENCES roles (id),
    PRIMARY KEY (user_id, role_id)
);
CREATE INDEX ix_user_roles_role ON user_roles (role_id);

CREATE TABLE role_permissions (
    role_id       SMALLINT NOT NULL REFERENCES roles (id),
    permission_id SMALLINT NOT NULL REFERENCES permissions (id),
    PRIMARY KEY (role_id, permission_id)
);
CREATE INDEX ix_role_permissions_permission ON role_permissions (permission_id);

INSERT INTO roles (id, name) VALUES
    (1, 'CUSTOMER'), (2, 'BANK_EMPLOYEE'), (3, 'LOAN_OFFICER'), (4, 'FRAUD_ANALYST'), (5, 'ADMIN');

INSERT INTO permissions (id, code, description) VALUES
    (1,  'ACCOUNT_READ_OWN',       'View own bank accounts and transactions'),
    (2,  'TRANSFER_CREATE',        'Transfer simulated money from own accounts'),
    (3,  'LOAN_APPLY',             'Apply for a loan'),
    (4,  'CHAT_USE',               'Use the AI assistant'),
    (5,  'CUSTOMER_READ_ASSIGNED', 'View assigned customers'),
    (6,  'KYC_REVIEW',             'Approve or reject KYC submissions'),
    (7,  'LOAN_REVIEW',            'Approve or reject loan applications'),
    (8,  'FRAUD_INVESTIGATE',      'Investigate fraud alerts'),
    (9,  'USER_READ',              'List users'),
    (10, 'USER_MANAGE',            'Create staff and enable or disable users'),
    (11, 'REPORT_READ',            'View reports'),
    (12, 'AUDIT_READ',             'View audit records'),
    (13, 'CUSTOMER_READ_ALL',      'View every customer profile');

-- ADMIN deliberately cannot approve loans or KYC: separation of duties.
INSERT INTO role_permissions (role_id, permission_id) VALUES
    (1, 1), (1, 2), (1, 3), (1, 4),
    (2, 5), (2, 6),
    (3, 7),
    (4, 8),
    (5, 9), (5, 10), (5, 11), (5, 12), (5, 13);
