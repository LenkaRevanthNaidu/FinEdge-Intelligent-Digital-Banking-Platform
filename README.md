# FinEdge – Intelligent Digital Banking Platform

A portfolio **simulation** of a digital bank. It never touches real money or real banking systems.

**Status: Day 1 of 5 is done.** Registration, login, JWT with refresh tokens, five roles and permission checks work. Accounts, transfers, loans, fraud, Kafka, Redis, the React UI and the AI assistant are not built yet. See the [checklist](docs/CHECKLIST.md).

- [Architecture, versions, database, risks and AWS costs](docs/ARCHITECTURE.md)
- [Day 1 lesson and interview questions](docs/DAY-1-LESSON.md)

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
docker compose up -d --wait    # starts PostgreSQL
cd backend
./mvnw spring-boot:run         # Windows: .\mvnw.cmd spring-boot:run
```

Open <http://localhost:8080/swagger-ui.html>.

1. Call `POST /api/v1/auth/register`, then `POST /api/v1/auth/login`.
2. Copy `accessToken`, press **Authorize** and paste it.
3. Call `GET /api/v1/customers/me` (works) and `GET /api/v1/admin/users` (403, because you are a customer).
4. Log in as the administrator from your `.env` file and call `GET /api/v1/admin/users` again.

## Test it

```bash
cd backend
./mvnw test      # 5 fast tests, no Docker needed
./mvnw verify    # also 24 integration tests against a real PostgreSQL, needs Docker
```

## If something goes wrong

| Symptom | Cause and fix |
|---|---|
| `Could not resolve placeholder 'DB_PASSWORD'` | `.env` is missing, or you did not start from `backend`. Run `node scripts/init-env.mjs`. |
| Port 5432 is already in use | Another PostgreSQL is running. Set `DB_PORT=5433` in `.env`. |
| `password authentication failed` | The database volume was created with an older `.env`. `docker compose down -v` deletes the local data and starts fresh. |
| `Could not find a valid Docker environment` | Start Docker Desktop before `verify`. |

## API so far

| Method and path | Who may call it |
|---|---|
| `POST /api/v1/auth/register`, `/login`, `/refresh`, `/logout` | Anyone |
| `GET /api/v1/customers/me` | CUSTOMER |
| `GET /api/v1/customers/{id}` | The customer who owns it, or `CUSTOMER_READ_ALL` |
| `GET /api/v1/admin/users` | `USER_READ` |
| `POST /api/v1/admin/users` (create staff) | `USER_MANAGE` |
| `PUT /api/v1/admin/users/{id}/status` | `USER_MANAGE` |
