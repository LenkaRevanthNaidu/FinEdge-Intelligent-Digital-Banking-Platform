# Day 3 lesson: loans, events, fraud and caching

Written for someone who knows Laravel. Java paths are under `backend/src/main/java/com/finedge/`.

## 1. What we built and why

A customer applies for a loan, an officer approves it and the money arrives. Every transfer is checked for fraud in the background, the customer gets notifications, and the dashboard summary comes from a cache.

The new idea is **doing work after the answer**. A transfer must not wait for a fraud check or a notification, and must not fail because one of them is broken.

## 2. Laravel to Spring Boot

| Laravel | Here | Difference to remember |
|---|---|---|
| `event(new TransferCompleted)` | `EventOutbox.add(topic, key, event)` | Saved in the database first, then sent to Kafka |
| `ShouldQueue` listener | `@KafkaListener` | Several groups can each read every message. A queue job is taken once |
| `$tries`, `$backoff` | `@RetryableTopic` | Failed messages wait in their own retry topic |
| `failed_jobs` table | Dead-letter topic | The message stays in Kafka to be looked at |
| `Cache::remember($key, 60, fn)` | `@Cacheable` | The method body is skipped when Redis has the answer |
| `Cache::forget($key)` | `@CacheEvict` | Runs after the commit here |
| `$schedule->everySecond()` | `@Scheduled` | Runs inside the application, no cron needed |

## 3. Loans

```
PENDING ──approve──▶ ACTIVE ──last instalment──▶ CLOSED
   └─────reject────▶ REJECTED
```

**EMI** is the same payment every month: `P × r × (1 + r)^n / ((1 + r)^n − 1)`, where `r` is the yearly rate divided by 1200. For 100,000 at 12% over 12 months it is 8,884.88. The first month's interest is 1% of 100,000, so 1,000.00 is interest and 7,884.88 repays the loan. Each month less is owed, so the interest part shrinks.

- `EmiCalculator` works with 34 digits and rounds only the result. The last instalment pays exactly what is left, so the principal always adds up.
- **Eligibility:** KYC is verified, no other application is waiting, and all instalments together use at most half of the monthly income.
- **Approval is one transaction:** decision, schedule, ledger entries, audit and event. If the account is frozen, everything is undone and the application stays `PENDING`.
- **Paying twice is harmless.** `/repayments/1/pay` names the instalment, so a repeat finds it paid and changes nothing.

## 4. Kafka in two minutes

| Word | Meaning |
|---|---|
| Topic | A named log of messages, such as `finedge.transactions` |
| Partition | A topic is split into parts. Order is kept inside one part only |
| Key | Messages with one key go to one partition. We use the account id, so one account's events stay in order |
| Consumer group | Shares the partitions between its members. Each group gets every message |
| Offset | How far a group has read |

```
transfer ─▶ outbox_events ─▶ finedge.transactions ─┬▶ group finedge-fraud ─────────▶ fraud_alerts ─▶ outbox ─▶ finedge.fraud
                                                   └▶ group finedge-notifications ─▶ notifications ◀──────────────┘
```

### Why an outbox table?

A database and Kafka cannot commit together:

| If we send to Kafka | What can go wrong |
|---|---|
| before the commit | The commit fails, but everyone was told that money moved |
| after the commit | The server stops in between, and nobody is ever told |

So the event is a **row in the same transaction** as the transfer. `OutboxRelay` sends waiting rows twice a second and marks them. If Kafka is down, they wait.

### Why can a message arrive twice?

If the server stops after sending but before marking, the event is sent again. This is *at least once* delivery. `ProcessedEvents` stores each event id **in the same transaction as the work**, so a repeat is skipped.

### Retries and dead letters

```
finedge.transactions ─fails─▶ .fraud-retry (3 times, 2 seconds apart) ─fails─▶ .fraud-dlt
```

The failed message steps aside, so the next ones are not blocked. The price is that it loses its place in the order. Broken JSON never gets better, so it goes to the dead-letter topic at once.

## 5. Fraud: points, not certainty

| Rule | Points |
|---|---|
| 50,000 or more | 50 |
| 5 transfers from one account in 10 minutes | 50 |
| 10,000 or more to a beneficiary added in the last 24 hours | 30 |
| 10,000 or more, leaving a tenth or less in the account | 30 |

50 points raise an alert and 80 make it `HIGH`. One weak sign is not enough, two are. The numbers are in `application.yml`.

An analyst takes the alert, may freeze the account, and closes it. Confirmed fraud leaves the account frozen. A false alarm releases the account only if **this** investigation froze it, because a bank employee may have had another reason.

Rules run **after** the transfer. That keeps transfers fast, but it finds fraud instead of preventing it. A real bank also has blocking checks for the worst cases.

## 6. Redis: cache-aside

```
GET /accounts/summary → in Redis? yes → answer
                                  no  → read PostgreSQL → store for 60 seconds → answer
a balance changes     → COMMIT → delete the cached summary
```

- **Delete, do not update.** The next reader builds it from the truth.
- **After the commit.** Deleting earlier lets a reader put the old balance straight back.
- **The 60 seconds are a safety net** for the rare reader that started before the commit and stored its answer after our delete.
- **Transfers never read the cache.** A test puts a false balance into Redis, and the transfer is still refused.
- **Redis down?** Errors are logged and PostgreSQL answers.

## 7. Follow one request

```
POST /api/v1/loans/{id}/approve
  → LoanController            @PreAuthorize LOAN_REVIEW
  → LoanService.approve       @Transactional starts
      1. LoanApplicationRepository.lock     a second officer waits here
      2. LoanApplication.approve            not PENDING → 409
      3. EmiCalculator.schedule             rows for loan_repayments
      4. LoanPostings.payOut                locks accounts, two ledger entries
      5. AuditService, EventOutbox          same transaction
  → COMMIT → cached summary deleted → 200
  … up to half a second later: OutboxRelay → Kafka → NotificationListener → notifications
```

## 8. New annotations

| Annotation | What it does |
|---|---|
| `@KafkaListener(topics, groupId)` | Calls the method for each message |
| `@RetryableTopic`, `@DltHandler` | Retry topics, and what to do when all tries failed |
| `@Scheduled(fixedDelay…)` | Runs again and again, with a pause after each run |
| `@Cacheable`, `@CacheEvict` | Read through the cache, delete from it |
| `@TransactionalEventListener(AFTER_COMMIT)` | Runs only if the transaction was saved |
| `@OneToMany(cascade = PERSIST)` | Saving a loan also saves its schedule |

## 9. How React will use this (Day 4)

- After a transfer, read the summary again. It is already fresh.
- Notifications arrive a moment later, so ask `/notifications/unread-count` every 30 seconds or so.
- The EMI calculator page calls `POST /loans/quote`. Do not repeat the formula in JavaScript.

## 10. Testing and debugging

- `EmiCalculatorTest`, `FraudScorerTest`: rules only, milliseconds.
- `MessagingIT`: a real Kafka, a repeated message, broken JSON, and an event that fails every time.
- Background results need patience: `eventually(...)` tries again until the check passes. Never use a fixed sleep in a test.

Two bugs the tests found, both good interview stories:

1. `save()` on a loan that was already loaded called Hibernate's `merge`, which stored empty copies of the schedule. A loaded entity needs no `save`: Hibernate writes its changes by itself.
2. Two officers approving together never paid twice, but the slower one got a 500. Locking the loan row first turned that into a clear 409.

```bash
docker compose exec postgres psql -U finedge -c "select id, topic, created_at, published_at from outbox_events order by id desc limit 10"
docker compose exec redis redis-cli --scan --pattern "finedge:*"
```

| You see | Look at |
|---|---|
| Log: `Kafka is not reachable, events stay in the outbox` | `docker compose up -d kafka`. Waiting events are then sent |
| No notification appears | `published_at` is empty: Kafka is down. It is filled: look for `ERROR` in the log |
| 422 `NOT_ELIGIBLE` | Instalments would use more than half of the income |
| 409 `NOT_YOUR_INVESTIGATION` | Call `/investigate` first, as the same analyst |

**Exercise:** add a fraud rule for transfers between midnight and 5 AM, India time, worth 20 points. Start with a test in `FraudScorerTest`.

## 11. Interview questions

**Why Kafka and not a direct method call?** The transfer should not wait for, or fail because of, a fraud check or notification. New consumers can be added without touching the transfer code.

**What is the transactional outbox?** Saving the event in the same database transaction as the change and sending it afterwards. It closes the gap between two systems that cannot commit together.

**Is this exactly once?** Delivery is at least once. The effect is once, because consumers remember event ids in the same transaction as their work.

**How do you keep messages in order?** Same key, same partition. A message that goes through a retry topic loses its place, so consumers must not depend on perfect order.

**What is a dead-letter topic?** Where a message goes after its last try, so it blocks nobody and is not lost.

**Why two consumer groups?** Each group gets every message. In one shared group, fraud and notifications would each see only some of them.

**Cache-aside or write-through?** Cache-aside: the application reads the cache, falls back to the database and deletes on change. It is simple and survives a cache outage.

**Can your cache be stale?** Yes, for at most 60 seconds in a rare race. That is fine for a dashboard and never acceptable for a transfer, which reads the locked row.

**How do you calculate EMI, and where can it go wrong?** With the formula above, in BigDecimal. Rounding each month leaves a few paise, so the last instalment takes the difference.

**What would you change for more traffic?** More partitions and consumers, scheduled deletion of old outbox and processed rows, and change data capture (Debezium) in place of polling the outbox.
