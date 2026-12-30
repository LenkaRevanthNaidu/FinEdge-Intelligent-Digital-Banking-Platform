# FinEdge – Intelligent Digital Banking Platform

[![CI](https://github.com/LenkaRevanthNaidu/FinEdge-Intelligent-Digital-Banking-Platform./actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/LenkaRevanthNaidu/FinEdge-Intelligent-Digital-Banking-Platform./actions/workflows/ci.yml)

A portfolio **simulation** of a digital bank. It never touches real money or real banking systems.

**Status: Days 1 to 4 of 5 are done.** Login, roles, KYC review, accounts, transfers, the double-entry ledger, loans, fraud alerts, Kafka notifications and the Redis cache work, and each has its pages. An AI assistant in a chat window answers questions about the bank's rules, names its sources, and shows customers their own balance, latest transactions and next EMI. See the [checklist](docs/CHECKLIST.md).

- [Code map: which class does what](docs/CODE-MAP.md)
- [Architecture, versions, database and risks](docs/ARCHITECTURE.md)
- [AWS design, prices and steps](docs/AWS-LESSON.md), a plan only
- [Day 1 lesson and interview questions](docs/DAY-1-LESSON.md)
- [Day 2 lesson and interview questions](docs/DAY-2-LESSON.md)
- [Day 3 lesson and interview questions](docs/DAY-3-LESSON.md)
- [Day 4 lesson and interview questions: React](docs/DAY-4-LESSON.md)
- [Daily bank job lesson: interest, overdue loans and late fees](docs/DAY-END-LESSON.md)
- [Reversal lesson: undoing a wrong or stolen transfer](docs/REVERSALS-LESSON.md)
- [One-time code lesson: a check before risky transfers](docs/OTP-LESSON.md)
- [Statement lesson: a PDF the customer can download](docs/STATEMENT-LESSON.md)
- [Email lesson: mails after a login and when money moves](docs/EMAIL-LESSON.md)
- [Mockito lesson: testing one class alone](docs/MOCKITO-LESSON.md)
- [Docker lesson: the whole bank with one command](docs/DOCKER-LESSON.md)
- [CI lesson: GitHub runs the tests for you](docs/CI-LESSON.md)
- [CD lesson: every merge publishes tested images](docs/CD-LESSON.md)
- [SonarQube lesson: code quality and test coverage](docs/SONARQUBE-LESSON.md)
- [Kubernetes lesson: a cluster that repairs itself, with Helm](docs/KUBERNETES-LESSON.md)
- [AI assistant lesson: RAG, tool calling and Spring AI](docs/ASSISTANT-LESSON.md)

## What you need

| Tool | Version | Check with |
|---|---|---|
| Java JDK | 21 or newer | `java -version` |
| Docker Desktop, running | Compose v2 | `docker compose version` |
| Node.js | 22.22.2 or newer | `node -v` |
| Git | any recent | `git --version` |

You do not need to install Maven. The wrapper (`mvnw`) downloads the right version.

## Run everything in Docker

You need only Docker and, for the first line, Node.js. From the project folder:

```bash
node scripts/init-env.mjs                            # once: creates .env with random secrets
docker compose --profile app up -d --build --wait    # the first time takes several minutes
```

Open <http://localhost:5173>. Swagger is at <http://localhost:8080/swagger-ui.html>. `docker compose --profile app down` stops it and keeps the data. Short of memory? `docker compose up -d --build --wait backend frontend` leaves out Kafka, Redis and Mailpit. The [Docker lesson](docs/DOCKER-LESSON.md) explains every part.

**Without building.** Every merge into `main` publishes both images on GitHub. This downloads the newest ones instead of building them (`.env` is still needed). The [CD lesson](docs/CD-LESSON.md) explains it:

```bash
docker compose -f docker-compose.yml -f docker-compose.published.yml --profile app up -d --wait
```

**On Kubernetes.** The Helm chart in `deploy/helm/finedge` installs the same five programs in a cluster. The [Kubernetes lesson](docs/KUBERNETES-LESSON.md) has the commands.

## Run it for development

The backend and the website run on your computer, so a code change needs no new image. From the project folder:

```bash
node scripts/init-env.mjs      # once: creates .env with random secrets
docker compose up -d --wait    # starts PostgreSQL, Kafka, Redis and Mailpit
cd backend
./mvnw spring-boot:run         # Windows: .\mvnw.cmd spring-boot:run
```

Then the website, in a second terminal from the project folder:

```bash
cd frontend
npm install                    # once, and again when package.json changed
npm run dev
```

Open <http://localhost:5173>. The administrator's login is in your `.env` file. See [a first tour](#a-first-tour).

**Add money** and paying a loan instalment with Razorpay need free Razorpay test keys in `.env`. Without them the rest of the bank works. The [payments lesson](docs/PAYMENTS-LESSON.md) shows how to get them. Live keys are refused.

**The AI assistant** writes its answers with a free Groq key in `.env`. Without one it only shows the matching policy text. The [assistant lesson](docs/ASSISTANT-LESSON.md) shows how to get the key.

**Mails** after a login and when money moves go to Mailpit, a test inbox at <http://localhost:8025>. Nothing leaves your computer. The [email lesson](docs/EMAIL-LESSON.md) shows how to send real ones through Gmail, to customers who confirmed their address.

**Short of memory?** `docker compose up -d --wait postgres` is enough. Without Kafka, events wait in the database, so fraud alerts, notifications and mails arrive once Kafka runs. Without Redis, summaries come from the database.

To use less memory for the website, replace `npm run dev` with `npm run build` and then `npm run preview`. The address stays the same, but code changes need a new build.

## A first tour

Use a private window for the second person, because all tabs of one browser share the login.

1. Open a profile as a customer, log in and send the KYC documents. `docs/postman/sample-document.pdf` works for both files.
2. As the administrator, add staff with the role *Bank employee* on **Users**, then assign the customer to them on **Customers**.
3. As the bank employee, approve the documents on **KYC review**.
4. As the customer, open an account. As the employee, deposit cash into it from **My customers**.
5. As the customer, transfer money and apply for a loan. A new beneficiary or a large amount asks for a one-time code, which the page shows as a simulated SMS. Add a *Loan officer* and a *Fraud analyst* to see their side. A transfer of ₹50,000 or more raises a fraud alert when Kafka runs.

## Try the API in Swagger

Open <http://localhost:8080/swagger-ui.html>.

1. Call `POST /api/v1/auth/register`, then `POST /api/v1/auth/login`.
2. Copy `accessToken`, press **Authorize** and paste it.
3. Call `GET /api/v1/customers/me` (works) and `GET /api/v1/admin/users` (403, because you are a customer).
4. Log in as the administrator from your `.env` file and call `GET /api/v1/admin/users` again.

## Test it

```bash
cd backend
./mvnw test      # 69 fast tests, no Docker needed
./mvnw verify    # also 151 integration tests against a real PostgreSQL, Kafka, Redis and Mailpit, needs Docker

cd ../frontend
npm test         # 49 tests, no backend needed
npm run lint
```

How good are the assistant's answers? This asks 20 questions with known answers and writes a score to `backend/target/ai-quality.md`. It needs the key in `.env` and Docker, takes about 4 minutes and uses 20 of the day's free requests:

```bash
cd backend
./mvnw verify "-Dtest=QualityCaseTest" "-Dit.test=AnswerQualityIT" "-Dai.quality=true"
```

## Try the whole bank in Postman

Start the app, then in Postman:

1. Import `docs/postman/FinEdge.postman_collection.json`.
2. In the collection's **Variables**, set `adminPassword` to `BOOTSTRAP_ADMIN_PASSWORD` from your `.env` file.
3. In both *submits KYC* requests, choose `docs/postman/sample-document.pdf` for the two files. Postman does not carry files over with a collection.
4. Run the collection from top to bottom. It creates two customers and an employee, moves money, takes a loan, investigates a fraud alert and checks that the books balance. The last assistant check needs an `AI_API_KEY`. Without one, that check fails.

Or run it without Postman, from the project folder:

```bash
npx newman run docs/postman/FinEdge.postman_collection.json --working-dir docs/postman --env-var "adminPassword=PASTE_IT_HERE"
```

## If something goes wrong

| Symptom | Cause and fix |
|---|---|
| `Could not resolve placeholder 'DB_PASSWORD'` | `.env` is missing, or you did not start from `backend`. Run `node scripts/init-env.mjs`. |
| Port 5432 is already in use | Another PostgreSQL is running. Set `DB_PORT=5433` in `.env`. |
| Port 9092 or 6379 is already in use | Set `KAFKA_PORT` or `REDIS_PORT` in `.env`, then run `docker compose up -d` again. |
| The website says the bank is not available | The backend is not running on port 8080. For another address set `BACKEND_URL` before `npm run dev`. |
| Port 5173 is already in use | The website already runs in another terminal or in Docker. `WEB_PORT` in `.env` moves the Docker one. |
| Port 8080 is already in use | The backend runs in IntelliJ and in Docker. Stop one of them. |
| Linux only: KYC documents cannot be saved in Docker | The container's user has id 1000 and must own the folder: `sudo chown -R 1000 storage`. |
| `password authentication failed` | The database volume was created with an older `.env`. `docker compose down -v` deletes the local data and starts fresh. |
| `Could not find a valid Docker environment` | Start Docker Desktop before `verify`. |

## API so far

| Method and path (after `/api/v1`) | Who may call it |
|---|---|
| `POST /auth/register`, `/login`, `/refresh`, `/logout` | Anyone |
| `GET /customers/me` | Customer |
| `GET /customers`, `GET /customers/{id}` | Admin: all. Employee: assigned customers. Customer: own id only |
| `PUT /customers/{id}/assignment` | Admin |
| `POST /kyc/submissions`, `GET /kyc/submissions/me` | Customer |
| `GET /kyc/submissions`, `GET /kyc/submissions/{id}`, `POST .../approve`, `POST .../reject` | Assigned employee |
| `GET /kyc/submissions/{id}/documents/{documentId}` | Owner or assigned employee |
| `POST /accounts`, `GET /accounts` | Customer |
| `GET /accounts/summary` (cached) | Customer |
| `GET /accounts/{id}`, `GET /accounts/{id}/transactions` | Owner or assigned employee |
| `GET /accounts/{id}/statement?from=&to=` (a PDF, at most one year) | Owner |
| `GET /customers/{id}/accounts`, `PUT /accounts/{id}/status` | Assigned employee |
| `GET`, `POST /beneficiaries`, `DELETE /beneficiaries/{id}` | Customer |
| `POST /transfers` (needs an `Idempotency-Key` header) | Customer, from own accounts |
| `POST /transfers/otp` (same key and body as the transfer that answered `OTP_REQUIRED`) | Customer, from own accounts |
| `POST /deposits` (needs an `Idempotency-Key` header) | Assigned employee |
| `GET /loans/products`, `POST /loans/quote` (EMI calculator) | Customer, loan officer |
| `POST /loans`, `GET /loans`, `POST /loans/{id}/repayments/{number}/pay` | Customer |
| `GET /loans/{id}` | Owner or loan officer |
| `GET /loans/review?status=`, `POST /loans/{id}/approve`, `.../reject` | Loan officer |
| `GET /fraud/alerts?status=`, `GET /fraud/alerts/{id}`, `POST .../investigate`, `.../freeze-account`, `.../close`, `.../return-money` (needs an `Idempotency-Key` header) | Fraud analyst |
| `POST /transfers/{id}/reversals` (needs an `Idempotency-Key` header) | Employee assigned to the sender |
| `POST /auth/password-reset` (asks for a link), `POST /auth/password-reset/confirm` | Everyone |
| `GET /email-confirmation`, `POST /email-confirmation` (sends a code), `POST /email-confirmation/confirm` | Any logged-in user, own address only |
| `GET /notifications`, `GET /notifications/unread-count`, `POST /notifications/{id}/read` | Any logged-in user, own only |
| `GET /payments/settings`, `GET`, `POST /payments/orders`, `POST /payments/orders/{id}/confirm`, `.../check` | Customer, own only |
| `POST /payments/loan-instalments` | Customer, for own loans |
| `POST /payments/razorpay/webhook` | Razorpay, proven by its signature |
| `POST /assistant/messages`, `GET /assistant/conversations`, `GET`, `DELETE /assistant/conversations/{id}` | Customer, own only |
| `GET /reports/reconciliation` | Admin |
| `GET /day-end`, `POST /day-end/close` (closes bank days, also future ones while `DAY_END_SIMULATION` is on) | Admin |
| `GET /admin/audit?actor=&action=&entityType=&entityId=&from=&to=`, `GET /admin/audit/actions` | Admin |
| `GET /admin/users`, `POST /admin/users`, `PUT /admin/users/{id}/status` | Admin |

Loan products, fraud points and limits are in `application.yml`: 100,000 per transfer, 200,000 per account per day (India time) and 1,000,000 per deposit. A one-time code is needed from 25,000 upwards, and for any amount in the first 24 hours after adding a beneficiary.
