# Architecture

## The shape

One Spring Boot application, split into modules that talk through small public interfaces (a *modular monolith*).

```mermaid
flowchart LR
    UI["React UI"] -->|REST + JWT| API
    subgraph API["Spring Boot application"]
        AUTH["auth (built)"] -->|CustomerOnboarding| CUST["customer and KYC (built)"]
        TXN["transaction and ledger (built)"] -->|"AccountDirectory, AccountPostings"| ACC["account (built)"]
        ACC -->|CustomerDirectory| CUST
        TXN -->|CustomerDirectory| CUST
        LOAN["loan (built)"] -->|LoanPostings| TXN
        PAY["payment (built)"] -->|TopUpPostings| TXN
        PAY -->|LoanInstalments| LOAN
        DAY["dayend (built)"] -->|LoanCollections| LOAN
        DAY -->|InterestPostings| TXN
        FRAUD["fraud (built)"] -->|AccountFreezing| ACC
        FRAUD -->|TransferHistory| TXN
        NOTE["notification (built)"]
        AI["assistant (built)"] -->|"OwnAccounts, read only"| ACC
        AI -->|"OwnTransactions, read only"| TXN
        AI -->|"OwnLoans, read only"| LOAN
        ADM["admin and reporting (Day 5)"]
    end
    API --> PG[("PostgreSQL + pgvector")]
    ACC -->|cached summaries| REDIS[("Redis")]
    API -->|outbox events| KAFKA[["Kafka"]]
    KAFKA -->|own consumer group| FRAUD
    KAFKA -->|own consumer group| NOTE
    AI -->|question and policy text| LLM["Groq free plan, or Ollama locally"]
```

**Why not microservices?** A transfer must debit one account, credit another and write the ledger in one database transaction. Inside one application that is one `@Transactional` method. Across services it needs sagas and compensation, which five days cannot pay for. The boundaries make later extraction possible: replace an interface call with REST or an event.

## Folders

```
finedge/
├── backend/
│   ├── pom.xml
│   └── src/main/
│       ├── java/com/finedge/
│       │   ├── common/          shared: errors, audit, config
│       │   ├── auth/            one folder per module
│       │   │   ├── web/         controllers, request and response JSON
│       │   │   ├── service/     business rules, transactions
│       │   │   ├── domain/      entities, repositories
│       │   │   └── config/      security setup
│       │   ├── customer/        profile, KYC, assignment
│       │   │   ├── api/         the ONLY package other modules may use
│       │   │   ├── storage/     uploaded files: local disk now, S3 later
│       │   │   └── web/ service/ domain/
│       │   ├── account/         balances and freezing: api/ web/ service/ domain/
│       │   ├── transaction/     transfers, ledger, beneficiaries: api/ web/ service/ domain/
│       │   ├── payment/         adding money and paying instalments with Razorpay test mode
│       │   ├── loan/            applications, EMI, repayments
│       │   ├── dayend/          daily bank job: interest, collection, late fees
│       │   ├── assistant/       AI assistant: policy search, answers with sources, saved chats
│       │   ├── fraud/           rules, alerts, investigations: also messaging/ for Kafka
│       │   └── notification/    messages made from events
│       └── resources/
│           ├── application.yml
│           └── db/migration/    Flyway SQL
├── frontend/
│   ├── vite.config.js           development server, passes /api to the backend
│   └── src/
│       ├── api/                 the only code that sends requests
│       ├── auth/                who is logged in
│       ├── components/          shared building blocks
│       ├── lib/                 hooks and formatting
│       ├── pages/               one folder per role
│       └── routes.jsx           pages and menu of each role
├── deploy/helm/finedge/         Helm chart for Kubernetes
├── docs/  scripts/  docker-compose.yml
```

`ModuleBoundaryTest` fails the build if a module uses another module's internals, or if modules depend on each other in a circle. Only the auth module knows roles, so when customer needs to ask "is this a bank employee?", it declares the `StaffDirectory` interface and auth implements it.

## Versions

| Part | Version | Note |
|---|---|---|
| Java | 21 | LTS |
| Spring Boot | 3.5.16 | Last free 3.x release. Free support ended in June 2026 |
| Spring Security, Hibernate, Flyway | 6.5.11, 6.6.53, 11.7.2 | Chosen by Spring Boot |
| springdoc (Swagger) | 2.10.3 | Built on Spring Boot 3.5.16 |
| PostgreSQL | 16 with pgvector | `pgvector/pgvector:pg16` |
| Testcontainers | 1.21.4 | Chosen by Spring Boot |
| Spring Kafka, Kafka client | 3.3.16, 3.9.2 | Chosen by Spring Boot |
| Kafka server | 3.9.2 | `apache/kafka-native`, a small build for development and testing |
| Redis | 7.4 | `redis:7.4-alpine` |
| Spring AI | 1.1.8 | The 2.x line needs Spring Boot 4 |
| React, React Router, Vite | 19.3.1, 8.5.5, 8.4.6 | Latest on 28 Dec 2026 |

## Database

Built on Day 1. `users` holds the login and `customers` holds the person, because staff log in too but are not customers.

```mermaid
erDiagram
    users ||--o{ user_roles : has
    roles ||--o{ user_roles : given
    roles ||--o{ role_permissions : has
    permissions ||--o{ role_permissions : given
    users ||--o| customers : "is"
    users ||--o{ refresh_tokens : "logs in with"
    users |o--o{ audit_logs : "acts in"
    users { uuid id PK
        varchar email UK
        varchar password_hash
        varchar status
        int failed_login_attempts
        timestamptz locked_until }
    customers { uuid id PK
        uuid user_id FK
        varchar first_name
        date date_of_birth
        varchar kyc_status }
    refresh_tokens { uuid id PK
        uuid user_id FK
        uuid family_id
        varchar token_hash UK
        timestamptz expires_at
        timestamptz revoked_at }
    audit_logs { bigint id PK
        uuid actor_user_id FK
        varchar action
        jsonb details }
```

Built on Day 2.

```mermaid
erDiagram
    users |o--o{ customers : "is assigned"
    customers ||--o{ kyc_submissions : sends
    kyc_submissions ||--|{ kyc_documents : contains
    customers |o--o{ bank_accounts : owns
    customers ||--o{ beneficiaries : saves
    bank_accounts ||--o{ beneficiaries : "is saved as"
    bank_accounts ||--o{ ledger_entries : "is posted to"
    transactions ||--|{ ledger_entries : "balances to zero"
    users ||--o{ transactions : starts
    kyc_submissions { uuid id PK
        uuid customer_id FK
        varchar status
        uuid reviewed_by FK
        varchar rejection_reason }
    kyc_documents { uuid id PK
        uuid submission_id FK
        varchar document_type
        varchar storage_key UK }
    bank_accounts { uuid id PK
        varchar account_number UK
        uuid customer_id FK
        varchar account_type
        varchar status
        numeric balance }
    beneficiaries { uuid id PK
        uuid customer_id FK
        uuid account_id FK
        varchar nickname }
    transactions { uuid id PK
        varchar type
        uuid initiated_by FK
        varchar idempotency_key
        varchar description }
    ledger_entries { bigint id PK
        uuid transaction_id FK
        uuid account_id FK
        varchar direction
        numeric amount
        numeric balance_after }
```

PostgreSQL enforces the most important rules itself, so a bug in Java cannot break them:

| Rule | How |
|---|---|
| A customer account never goes below zero | `CHECK` constraint |
| Debits equal credits in every transaction | Deferred constraint trigger, checked at commit |
| Ledger history never changes | Trigger that refuses `UPDATE` and `DELETE` |
| One request creates one transaction | Unique `(initiated_by, idempotency_key)` |
| One waiting KYC submission and one waiting loan application per customer | Partial unique indexes |
| One fraud alert per transaction | Unique `transaction_id` |

Built on Day 3. `outbox_events` and `processed_events` stand alone on purpose: they carry events, not business data.

```mermaid
erDiagram
    customers ||--o{ loan_applications : requests
    bank_accounts ||--o{ loan_applications : "is paid into"
    loan_applications ||--o{ loan_repayments : schedules
    transactions |o--o| loan_repayments : pays
    transactions ||--o| fraud_alerts : triggers
    fraud_alerts ||--o| fraud_investigations : "is reviewed in"
    users ||--o{ notifications : receives
    loan_applications { uuid id PK
        varchar loan_type
        numeric amount
        numeric annual_rate
        numeric monthly_instalment
        varchar status }
    loan_repayments { uuid id PK
        uuid loan_id FK
        int instalment_number
        date due_date
        numeric principal
        numeric interest
        timestamptz paid_at }
    fraud_alerts { uuid id PK
        uuid transaction_id FK
        int risk_score
        jsonb reasons
        varchar status }
    fraud_investigations { uuid id PK
        uuid alert_id FK
        uuid analyst_id FK
        boolean froze_account
        varchar notes }
    notifications { uuid id PK
        uuid user_id FK
        varchar title
        timestamptz read_at }
    outbox_events { bigint id PK
        uuid event_id UK
        varchar topic
        text payload
        timestamptz published_at }
    processed_events { varchar consumer PK
        uuid event_id PK }
```

The AI assistant's tables. `document_chunks` holds policy text only and has no link to customers.

```mermaid
erDiagram
    users ||--o{ chatbot_conversations : has
    users ||--o{ chatbot_usage : "asks per day"
    chatbot_conversations ||--o{ chatbot_messages : contains
    chatbot_conversations { uuid id PK
        uuid user_id FK
        varchar title }
    chatbot_messages { uuid id PK
        uuid conversation_id FK
        text question
        text answer
        varchar kind
        jsonb sources }
    chatbot_usage { uuid user_id PK
        date day PK
        integer questions }
    document_chunks { uuid id PK
        text content
        jsonb metadata
        vector embedding "384 numbers" }
```

Money columns are `NUMERIC(19,2)` in PostgreSQL and `BigDecimal` in Java. JSON sends money as text, because JavaScript numbers are floating point.

## Highest risks

| Risk | What goes wrong | Plan |
|---|---|---|
| Two transfers at once | Both read the same balance and the account is overdrawn | **Done:** both account rows are locked in a fixed order, tested with parallel requests |
| Client retries a transfer | The customer is charged twice | **Done:** idempotency key with a unique constraint |
| Kafka and the database disagree | Money moves but the event is lost | **Done:** save the event in an outbox table in the same transaction, publish afterwards |
| Day 4 holds React **and** AI | Neither gets finished | **Done:** the website first, then the assistant |
| Laptop memory | Kafka, PostgreSQL, Redis, a local LLM and Kubernetes together may not fit | Compose for daily work, start Kubernetes only on Day 5 |
| Changing the embedding model | Vector sizes differ, so stored vectors become useless | **Done:** all-MiniLM-L6-v2 with 384 numbers. The column has this size, so another model needs a migration |
| Spring Boot 3.5 is out of free support | No new security fixes | Local use only, upgrade before any public deployment |

## AWS cost risks

Nothing has been created in AWS, and FinEdge does not need AWS to run. Prices below were read on 27 Dec 2026 and vary by region, so check again before use.

| Item | Risk |
|---|---|
| Free Tier | Accounts created before 15 July 2025 use the older 12-month programme. Newer accounts get credits, and their free plan ends after 6 months or when credits run out. [Source](https://aws.amazon.com/blogs/aws/aws-free-tier-update-new-customers-can-get-started-and-explore-aws-with-up-to-200-in-credits) |
| Public IPv4 address | $0.005 per hour, about $3.65 a month each, even when idle. [Source](https://aws.amazon.com/vpc/pricing/) |
| NAT Gateway | $0.045 per hour in Ohio, about $33 a month before data. We will not use one. [Source](https://aws.amazon.com/vpc/pricing/) |
| ECR private storage | $0.10 per GB per month. [Source](https://aws.amazon.com/ecr/pricing/) |
| EC2, RDS | Charged while running. Their disks are charged even when stopped |
| Budgets | Alerts are free, but an alert **does not stop** spending. [Source](https://aws.amazon.com/aws-cost-management/aws-budgets/pricing) |

**Do this now, it is free:** in the AWS console open *Billing and Cost Management*. Note your account's creation date and plan under *Free Tier*, then create a small monthly budget with an email alert under *Budgets*.
