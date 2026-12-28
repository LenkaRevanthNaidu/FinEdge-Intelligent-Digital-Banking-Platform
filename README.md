# FinEdge – Intelligent Digital Banking Platform

A portfolio **simulation** of a digital bank. It never touches real money or real banking systems.

**Status: Day 3 of 5 is done.** Login, roles, KYC review, accounts, transfers, the double-entry ledger, loans, fraud alerts, Kafka notifications and the Redis cache work. The React UI and the AI assistant are not built yet. See the [checklist](docs/CHECKLIST.md).

- [Code map: which class does what](docs/CODE-MAP.md)
- [Architecture, versions, database, risks and AWS costs](docs/ARCHITECTURE.md)
- [Day 1 lesson and interview questions](docs/DAY-1-LESSON.md)
- [Day 2 lesson and interview questions](docs/DAY-2-LESSON.md)
- [Day 3 lesson and interview questions](docs/DAY-3-LESSON.md)

## What you need

| Tool | Version | Check with |
|---|---|---|
| Java JDK | 21 or newer | `java -version` |
| Docker Desktop, running | Compose v2 | `docker compose version` |
| Node.js | 22.22 or newer | `node -v` |
| Git | any recent | `git --version` |

You do not need to install Maven. The wrapper (`mvnw`) downloads the right version.

## Run it

From the project folder:

```bash
node scripts/init-env.mjs      # once: creates .env with random secrets
docker compose up -d --wait    # starts PostgreSQL, Kafka and Redis
cd backend
./mvnw spring-boot:run         # Windows: .\mvnw.cmd spring-boot:run
```

**Short of memory?** `docker compose up -d --wait postgres` is enough. Without Kafka, events wait in the database, so fraud alerts and notifications arrive once Kafka runs. Without Redis, summaries come from the database.

Open <http://localhost:8080/swagger-ui.html>.

1. Call `POST /api/v1/auth/register`, then `POST /api/v1/auth/login`.
2. Copy `accessToken`, press **Authorize** and paste it.
3. Call `GET /api/v1/customers/me` (works) and `GET /api/v1/admin/users` (403, because you are a customer).
4. Log in as the administrator from your `.env` file and call `GET /api/v1/admin/users` again.

## Test it

```bash
cd backend
./mvnw test      # 22 fast tests, no Docker needed
./mvnw verify    # also 72 integration tests against a real PostgreSQL, Kafka and Redis, needs Docker
```

## Try the whole bank in Postman

Start the app, then in Postman:

1. Import `docs/postman/FinEdge.postman_collection.json`.
2. In the collection's **Variables**, set `adminPassword` to `BOOTSTRAP_ADMIN_PASSWORD` from your `.env` file.
3. In both *submits KYC* requests, choose `docs/postman/sample-document.pdf` for the two files. Postman does not carry files over with a collection.
4. Run the collection from top to bottom. It creates two customers and an employee, moves money, takes a loan, investigates a fraud alert and checks that the books balance.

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
| `GET /customers/{id}/accounts`, `PUT /accounts/{id}/status` | Assigned employee |
| `GET`, `POST /beneficiaries`, `DELETE /beneficiaries/{id}` | Customer |
| `POST /transfers` (needs an `Idempotency-Key` header) | Customer, from own accounts |
| `POST /deposits` (needs an `Idempotency-Key` header) | Assigned employee |
| `GET /loans/products`, `POST /loans/quote` (EMI calculator) | Customer, loan officer |
| `POST /loans`, `GET /loans`, `POST /loans/{id}/repayments/{number}/pay` | Customer |
| `GET /loans/{id}` | Owner or loan officer |
| `GET /loans/review?status=`, `POST /loans/{id}/approve`, `.../reject` | Loan officer |
| `GET /fraud/alerts?status=`, `GET /fraud/alerts/{id}`, `POST .../investigate`, `.../freeze-account`, `.../close` | Fraud analyst |
| `GET /notifications`, `GET /notifications/unread-count`, `POST /notifications/{id}/read` | Any logged-in user, own only |
| `GET /reports/reconciliation` | Admin |
| `GET /admin/users`, `POST /admin/users`, `PUT /admin/users/{id}/status` | Admin |

Loan products, fraud points and limits are in `application.yml`: 100,000 per transfer, 200,000 per account per day (India time) and 1,000,000 per deposit.
