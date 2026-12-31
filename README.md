# FinEdge – Intelligent Digital Banking Platform

[![CI](https://github.com/LenkaRevanthNaidu/FinEdge-Intelligent-Digital-Banking-Platform/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/LenkaRevanthNaidu/FinEdge-Intelligent-Digital-Banking-Platform/actions/workflows/ci.yml)

A digital bank you can run on your own computer: accounts, transfers with a double-entry ledger, loans, fraud alerts and an AI assistant that names its sources. Built with Java 21, Spring Boot, React, PostgreSQL, Kafka and Redis.

**Live demo:** <https://finedge-revanth.duckdns.org>, on an AWS server until about March 2027.

> **This is a simulation.** It is a portfolio project, not a bank. It holds no real money and connects to no real banking system. Use invented personal data only.

![A customer's dashboard with the AI assistant open](docs/images/assistant.png)

## What it does

| Who | What they can do |
|---|---|
| **Customer** | Sign up, send KYC documents, open accounts, save beneficiaries, transfer money, download a PDF statement, apply for a loan and pay it back, ask the AI assistant |
| **Bank employee** | Review KYC documents, take cash deposits, freeze accounts and reverse wrong transfers, only for assigned customers |
| **Loan officer** | Approve or reject loan applications |
| **Fraud analyst** | Investigate alerts, freeze the account, return stolen money |
| **Administrator** | Manage users, assign customers, close bank days, check that the books balance, search the audit records |

| A one-time code before a risky transfer | A fraud alert after the money was returned |
|---|---|
| ![One-time code dialog](docs/images/one-time-code.png) | ![Fraud alert with risk score 80](docs/images/fraud-alert.png) |

## What is worth a look

- **Transfers are safe under pressure.** Both accounts are locked in a fixed order, an idempotency key stops double payments, and balances, ledger entries, audit record and event are saved together or not at all. Tests send requests in parallel to prove it. Start at [`MoneyMovementService`](backend/src/main/java/com/finedge/transaction/service/MoneyMovementService.java) and [`TransferIT`](backend/src/test/java/com/finedge/transaction/TransferIT.java).
- **The database guards the money too.** PostgreSQL itself refuses an overdraft, an unbalanced transaction and any change to old ledger entries.
- **No event gets lost.** Events go into an outbox table with the transfer and then to Kafka. Consumers skip repeats, retry failures and park what still fails in a dead-letter topic.
- **The AI cannot do harm.** It answers from policy documents (RAG with pgvector) and shows its source. Its tools only read, and only the logged-in customer's data. A balance is written by Java and never sent to the AI service.
- **Module boundaries are tested.** One application, split into modules. A test fails the build when one module reaches into another.

## How it is built

```mermaid
flowchart LR
    UI["React website"] -->|"REST + JWT"| APP["Spring Boot application<br/>auth, customer, account, transaction,<br/>loan, payment, fraud, notification,<br/>dayend, assistant"]
    APP --> PG[("PostgreSQL<br/>+ pgvector")]
    APP -->|"cached summaries"| REDIS[("Redis")]
    APP <-->|"events"| KAFKA[["Kafka"]]
    APP -->|"mails"| MAIL["Mailpit test inbox<br/>or Gmail"]
    APP -->|"question and policy text"| LLM["Groq or Ollama"]
    APP -->|"test payments"| RAZ["Razorpay test mode"]
```

| Part | Used |
|---|---|
| Backend | Java 21, Spring Boot 3.5, Spring Security with JWT, Spring Data JPA, Flyway, Spring Kafka, Spring AI |
| Website | React 19, React Router, Vite, plain CSS |
| Data | PostgreSQL 16 with pgvector, Redis 7.4, Kafka 3.9 |
| Tests | JUnit 5, Mockito, Testcontainers, Vitest, Postman |
| Delivery | Docker Compose, GitHub Actions, Helm chart for Kubernetes, SonarQube |

Why a modular monolith and not microservices, the database diagrams and the risks: [Architecture](docs/ARCHITECTURE.md).

## Start it

You need Docker, and Node.js for the first line. From the project folder:

```bash
node scripts/init-env.mjs                            # once: creates .env with random secrets
docker compose --profile app up -d --build --wait    # the first time takes several minutes
```

Open <http://localhost:5173>. The administrator's login is in the new `.env` file. The bank starts empty, so follow the [first tour](docs/RUNNING.md#4-a-first-tour) to add a customer and staff. Swagger is at <http://localhost:8080/swagger-ui.html> and the test inbox at <http://localhost:8025>.

Stop it with `docker compose --profile app down`. The data stays.

The AI assistant needs a free Groq key to write answers, and "Add money" needs free Razorpay test keys. Everything else works without them. [Running FinEdge](docs/RUNNING.md) has the settings, the development setup, Kubernetes, Postman and help when something fails.

## Tests

```bash
cd backend
./mvnw test      # 103 fast tests, no Docker needed
./mvnw verify    # also 163 integration tests with a real PostgreSQL, Kafka, Redis and Mailpit, needs Docker

cd ../frontend
npm ci
npm test         # 53 tests
```

GitHub runs all of them on every pull request, starts the whole bank in Docker and installs the Helm chart on a small Kubernetes cluster. After a merge it publishes both images.

## What is not done or not proven

| Part | State |
|---|---|
| Public website | [Live](https://finedge-revanth.duckdns.org) since 30 December 2026: one server, a demo without an uptime promise |
| AWS | In use: one EC2 server with Docker Compose, an IAM role, Session Manager and a security group, with an Elastic IP and Caddy for HTTPS. A first database backup is in S3, made by hand and not yet restored as a test. Not in use yet: the CloudWatch alarm with SNS email. SQS, ECR and RDS are [explained only](docs/AWS-LESSON.md) |
| Kubernetes | Tested on Kind, a practice cluster on one machine. Never on several machines, and the live demo does not use it |
| Razorpay | "Add money" works on the live demo with a completed payment in Razorpay's test mode. Paying a loan instalment this way was tested with a stand-in only |
| Mails through Gmail | Login mails arrive from the live demo through a real Gmail account. Not every kind of mail was checked there, and the automatic tests use a test inbox, not Gmail |
| SonarQube | Scanned with a local server. The scan on GitHub is built but not switched on |
| Spring Boot 3.5 | Its free support ended in June 2026. The live demo still runs on it, so the upgrade is open work |

Smaller limits, such as no per-IP rate limit and unencrypted KYC files, are in the [known gaps](docs/CHECKLIST.md#known-gaps).

## Documentation

**Start here:** [Running FinEdge](docs/RUNNING.md) · [API](docs/API.md) · [Architecture](docs/ARCHITECTURE.md) · [Code map](docs/CODE-MAP.md) · [Checklist and known gaps](docs/CHECKLIST.md) · [Interview notes](docs/INTERVIEW-NOTES.md)

Each lesson explains one part, compares it with Laravel and ends with interview questions.

| Topic | Lessons |
|---|---|
| Core bank | [Login and permissions](docs/DAY-1-LESSON.md) · [KYC, transfers and ledger](docs/DAY-2-LESSON.md) · [Loans, Kafka, fraud and Redis](docs/DAY-3-LESSON.md) · [React website](docs/DAY-4-LESSON.md) |
| Banking features | [Daily bank job](docs/DAY-END-LESSON.md) · [Reversals](docs/REVERSALS-LESSON.md) · [One-time codes](docs/OTP-LESSON.md) · [Audit page](docs/AUDIT-LESSON.md) · [PDF statement](docs/STATEMENT-LESSON.md) · [Mails and forgot password](docs/EMAIL-LESSON.md) · [Razorpay test payments](docs/PAYMENTS-LESSON.md) |
| AI | [RAG, tool calling and Spring AI](docs/ASSISTANT-LESSON.md) |
| Testing and quality | [Mockito](docs/MOCKITO-LESSON.md) · [SonarQube](docs/SONARQUBE-LESSON.md) |
| Delivery | [Docker](docs/DOCKER-LESSON.md) · [CI](docs/CI-LESSON.md) · [CD](docs/CD-LESSON.md) · [Kubernetes](docs/KUBERNETES-LESSON.md) · [AWS](docs/AWS-LESSON.md) |
