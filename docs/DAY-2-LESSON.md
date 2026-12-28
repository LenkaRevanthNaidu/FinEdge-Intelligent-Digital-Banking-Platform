# Day 2 lesson: moving money safely

Written for someone who knows Laravel. Java paths are under `backend/src/main/java/com/finedge/`.

## 1. What we built and why

A customer proves who they are (KYC), a bank employee approves it, the customer opens an account, saves a beneficiary and sends money. Every movement is written to a ledger that must always add up.

Transfers are the heart of the project. Interviewers will ask what happens when two requests arrive together, when a client retries, or when the server stops halfway. Day 2 has an answer, and a test, for each.

## 2. Laravel to Spring Boot

| Laravel | Here | Difference to remember |
|---|---|---|
| `$request->file('x')->store()` | `MultipartFile`, then our `DocumentStorage` | An interface, so S3 can replace the disk later |
| `lockForUpdate()` | `@Lock(PESSIMISTIC_WRITE)` | The same SQL: `SELECT ... FOR UPDATE` |
| `DB::transaction(fn)` | `@Transactional` on the method | `Propagation.MANDATORY` means "refuse to run without one" |
| Query scope `forUser($id)` | Owner inside the query or filter | A stranger's id gives 404 |
| `decimal:2` cast | `BigDecimal` | Compare with `compareTo`, never `equals` |
| `$user->can()` plus a policy | `@PreAuthorize` plus an ownership check | The permission says *what*, the check says *whose* |
| `config('bank.limit')` | `TransactionProperties` record | Wrong values stop startup |
| Service provider `bind(Interface, Class)` | `@Component` that implements the interface | Spring finds the implementation by itself |

## 3. KYC: a small workflow

```
NOT_SUBMITTED ──submit──▶ PENDING_REVIEW ──approve──▶ VERIFIED
                               │  ▲
                            reject │ submit again
                               ▼  │
                             REJECTED
```

- **The entity guards its own rules.** `KycSubmission.approve` refuses a second decision, so no caller can forget the check.
- **Only the assigned employee** can see or decide a submission. The admin assigns employees but cannot approve, which is separation of duties.
- **File names lie.** `UploadedDocument` reads the first bytes to find the real type, stores the file under a random name and sends it back as a download. A script renamed to `passport.pdf` is refused.
- **A rollback does not delete files.** The database undoes its rows, but a file on disk stays. `KycService.deleteIfRolledBack` removes it.

## 4. Double entry in two minutes

Every transaction has two sides that add up to zero.

| Asha pays Ravi 250 | Direction | Balance after |
|---|---|---|
| Asha's account | DEBIT 250 | 750 |
| Ravi's account | CREDIT 250 | 250 |

Money cannot appear from nowhere, so a cash deposit also needs a second side: the bank's own `INTERNAL-CASH` account. It goes negative by the amount customers hold. Therefore **all balances together are always exactly zero**, and one sum proves it.

We store the balance on the account *and* can calculate it from the ledger. The stored one is fast. `ReconciliationService` checks that both agree.

## 5. Follow one request: a transfer

```
POST /api/v1/transfers   Idempotency-Key: 6f1c...
  → TransactionController        permission, amount has at most 2 decimals
  → MoneyMovementService.transfer          @Transactional starts
      1. Is "from" my account?             no → 404
      2. Lock both account rows            others now wait here
      3. Did I already do this key?        yes → return the first answer (200)
      4. Is "to" mine or a beneficiary?    no → 422
      5. Transfer limit and daily limit
      → LedgerService.post
          6. insert transactions
          7. BankAccount.debit, .credit    checks frozen and balance
          8. insert two ledger_entries
      9. insert audit_logs
  → COMMIT                       PostgreSQL checks that debits equal credits
  → 201 with the receipt
```

If any step fails, everything is undone.

### Why lock? The lost update

Without a lock, with 100 in the account:

| Request A | Request B |
|---|---|
| reads 100 | reads 100 |
| 100 − 80 = 20, saves 20 | 100 − 80 = 20, saves 20 |

160 left the account and the balance says 20. With `FOR UPDATE`, B waits, then reads 20 and is refused.

### Why lock in a fixed order? Deadlock

Asha pays Ravi while Ravi pays Asha. If each request locks its own account first, both wait for the other forever. `BankAccountRepository.lockAll` sorts by id, so both want the same row first and one simply waits.

### Why check the key *after* the lock?

Two copies of one request arrive together. If we checked before the lock, both would find nothing and both would pay. After the lock, the second sees what the first one saved.

### A Hibernate trap

Hibernate remembers entities it has read in a transaction. If we loaded an account *before* locking it, we could keep using the old balance. So lookups before the lock return a small record, `AccountRef`, that has no balance at all.

## 6. New annotations

| Annotation | What it does |
|---|---|
| `@Transactional(propagation = MANDATORY)` | Joins the caller's transaction, or fails if there is none |
| `@Transactional(isolation = REPEATABLE_READ)` | All queries see the same moment. Reconciliation needs it |
| `@Lock(PESSIMISTIC_WRITE)` | `SELECT ... FOR UPDATE` |
| `@ModelAttribute` | Form fields and files into a record. `@RequestBody` is for JSON |
| `@RequestHeader` | Reads one header, here `Idempotency-Key` |
| `@Digits`, `@Positive` | Validation for money |
| `@Immutable` | Hibernate never updates this entity |
| `@EntityGraph` | Loads a relation in the same query, against N+1 |

## 7. How React will use this (Day 4)

- Create the key once when the form opens: `crypto.randomUUID()`. Send the **same** key when retrying and a new one for a new payment.
- Amounts arrive as text, `"1250.50"`. Show them as they are, and never calculate balances in JavaScript.
- Use `code`, such as `INSUFFICIENT_FUNDS`, to choose the message. The text may change, the code does not.

## 8. Testing and debugging

- `AccountRulesTest`: rules of one account, no Spring, milliseconds.
- `TransferIT`: many real requests at the same time against a real PostgreSQL.
- `LedgerIT`: goes around the Java code and proves that the database itself refuses bad data.

A concurrency test that cannot fail proves nothing, so we tried it: with the lock removed, four tests failed, and with the accounts locked one by one, PostgreSQL reported deadlocks.

See the ledger yourself:

```bash
docker compose exec postgres psql -U finedge -c "select a.account_number, e.direction, e.amount, e.balance_after from ledger_entries e join bank_accounts a on a.id = e.account_id order by e.id"
docker compose exec postgres psql -U finedge -c "select sum(balance) from bank_accounts"
docker compose exec postgres psql -U finedge -c "update ledger_entries set amount = 1"
```

The second prints `0.00`. The third is refused, once there is at least one entry.

| You see | Look at |
|---|---|
| 422 `KYC_REQUIRED` | The employee has not approved yet |
| 422 `BENEFICIARY_REQUIRED` | Save the account first, or the number is wrong |
| 400 without an error code on a transfer | The `Idempotency-Key` header is missing or shorter than 8 characters |
| 409 `IDEMPOTENCY_KEY_REUSED` | Same key, different payment. Use a new key |
| 404 for an employee | The customer is assigned to somebody else |

**Exercise:** let a customer rename a beneficiary with `PUT /api/v1/beneficiaries/{id}`. Another customer must get 404. Write that test first.

## 9. Interview questions

**Why BigDecimal and not double?** Double is binary, so 0.1 + 0.2 becomes 0.30000000000000004. BigDecimal stores decimals exactly. The column is `NUMERIC(19,2)`.

**How do you stop two transfers from overdrawing an account?** Both lock the account row with `SELECT ... FOR UPDATE`, so the second reads the balance the first one left. A `CHECK (balance >= 0)` in the database is the second line of defence.

**Why pessimistic and not optimistic locking here?** Conflicts on one account are expected, and a customer should wait a few milliseconds rather than get "try again". We keep `@Version` as a safety net for code that forgets the lock.

**How do you prevent deadlocks?** Always lock rows in the same order, here by id, and keep transactions short. PostgreSQL still ends a deadlock if one happens, and we answer 409, which is safe to retry.

**What is idempotency?** Doing the same request twice has the effect of doing it once. The client sends a unique key, we store it with the transaction, and a repeat gets the first receipt.

**Why not check only for duplicates by amount and receiver?** Paying a friend 100 twice can be intended. Only the client knows whether it is a retry.

**What happens if the server stops after the debit?** Nothing was committed, so PostgreSQL undoes the debit. The client retries with the same key.

**Why store the balance if the ledger has it?** Adding up years of entries for every transfer is slow. We store it, change it in the same transaction as the entries, and reconcile.

**How would you correct a wrong transfer?** Never edit it. Add a new, opposite transaction, so the history shows both.

**404 or 403 for another customer's account?** 404. A 403 would confirm that the account exists.

**What would you change for microservices?** `AccountPostings` would become a remote call, and one database transaction could no longer cover both sides. We would need a saga with compensating transactions. That is the main reason these modules still share one application.
