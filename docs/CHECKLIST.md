# Five-day checklist

`[x]` means built **and** tested. Each day ends with something that runs.

## Day 1 – Foundation and security
- [x] Maven project, Spring Boot, module folders and a test that guards module boundaries
- [x] PostgreSQL with pgvector in Docker Compose, Flyway migrations
- [x] Users, roles, permissions, customers, refresh tokens and audit logs
- [x] Registration, login, refresh rotation, logout, lockout after 5 wrong passwords
- [x] Five roles, permission checks, profile ownership check, staff management
- [x] 29 automated tests, Swagger UI

## Day 2 – Core banking (most important day)
- [ ] KYC submission, document upload, employee assignment and review
- [ ] Savings and current accounts, freeze and unfreeze
- [ ] Beneficiaries
- [ ] Transfers: limits, idempotency key, row locks, balanced ledger entries
- [ ] Concurrency tests that prove money is never created or lost
- [ ] Transaction history, reconciliation check, Postman collection

## Day 3 – Loans and events
- [ ] Loan application, eligibility, EMI, approval, repayment schedule
- [ ] Kafka with an outbox table, retries and dead-letter topics
- [ ] Fraud rules, risk score, alerts and investigation
- [ ] Notifications from events
- [ ] Redis summaries with TTL and invalidation

## Day 4 – React and AI
- [ ] Login, layout and customer pages
- [ ] Staff pages: KYC, loans, fraud, admin
- [ ] Policy documents, chunking, embeddings, search, cited answers, conversation history
- [ ] Tests that the assistant cannot act or show another customer's data

## Day 5 – Delivery
- [ ] Dockerfiles, full Compose stack
- [ ] GitHub Actions, SonarQube
- [ ] Kubernetes manifests, Helm chart, run on Kind
- [ ] AWS design (nothing created without approval), final docs, interview notes

## Cut first if time runs out
Charts, role-editing screens, live customer data in the chatbot, SNS/SQS code. **Never cut:** ledger correctness, permission checks, transfer tests.

## Known gaps after Day 1
- Permissions for later modules are stored, but only `USER_READ`, `USER_MANAGE` and `CUSTOMER_READ_ALL` guard endpoints so far.
- An access token keeps working for up to 10 minutes after logout or after an account is disabled.
- Registration says when an email is taken. A production bank would confirm by email instead.
- There is no per-IP rate limit, password reset or email verification.
