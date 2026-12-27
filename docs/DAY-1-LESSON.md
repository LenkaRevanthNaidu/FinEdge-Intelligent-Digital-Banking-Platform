# Day 1 lesson: login, tokens and permissions

Written for someone who knows Laravel. Java paths are under `backend/src/main/java/com/finedge/`.

## 1. What we built and why

A bank must know **who you are** (authentication) and **what you may do** (authorization) before anything else is safe to build. Day 1 is that foundation: sign-up, login, sessions, five roles, and an audit trail.

## 2. Laravel to Spring Boot

| Laravel | Here | Difference to remember |
|---|---|---|
| Composer, `composer.json` | Maven, `pom.xml` | The parent POM picks compatible versions for you |
| Service container | Spring container, `@Service` | Objects are created once at startup and shared by all requests, so never keep per-request data in a field |
| `.env` read automatically | `spring.config.import` in `application.yml` | Spring does not read `.env` unless told to |
| Migrations in PHP | Flyway SQL files | Never edit a migration that has already run. Add a new one |
| Eloquent (Active Record) `$user->save()` | JPA repository, `users.save(user)` | Changing a loaded entity inside a transaction is saved automatically ("dirty checking") |
| Form Request | A record with `@NotBlank`, `@Email`, plus `@Valid` | |
| API Resource | A response record such as `UserView` | |
| Middleware | Security filter chain | |
| Policy, `can:` | `@PreAuthorize` | |
| `DB::transaction()` | `@Transactional` | Works only when called from *another* class |
| Sanctum token | JWT plus refresh token | |
| Exception handler | `@RestControllerAdvice` | |

## 3. Follow one request: registration

```
POST /api/v1/auth/register
  → security filter chain   is this path public? yes
  → AuthController          JSON becomes a record, @Valid checks it
  → AuthService.register    @Transactional starts
      → UserAccounts        hashes the password, inserts into users
      → CustomerOnboarding  customer module checks the age, inserts into customers
      → AuditService        inserts into audit_logs
  → commit                  all three rows, or none
  → 201 with UserView       no password hash
```

The test `rollsBackTheLoginWhenTheProfileIsRefused` proves the "or none" part: an underage applicant leaves no row in `users`.

Two details worth explaining in an interview:

- **The client cannot choose a role.** `RegisterRequest` has no role field, so sending `"role":"ADMIN"` does nothing. In Laravel terms, this is mass-assignment protection by design.
- **Duplicate emails are stopped twice.** The code checks first to give a friendly message, but two requests can pass that check together. The database's unique constraint is the real guard.

## 4. Follow one request: login and tokens

Login returns two tokens with different jobs.

| | Access token | Refresh token |
|---|---|---|
| Form | JWT, signed | Random text |
| Lives | 10 minutes | 7 days from login |
| Sent as | `Authorization` header | HttpOnly cookie, only to `/api/v1/auth` |
| Checked by | Signature, no database | Database row |
| Can be cancelled | No, it just expires | Yes, at once |

**Why two?** Checking a JWT needs no database, so it is fast, but it cannot be cancelled. We keep it short-lived and use the cancellable refresh token to get new ones.

**Rotation.** Each refresh token works once. If a used one appears again, somebody has a copy. We cannot tell the thief from the customer, so `AuthService.refresh` ends that whole login (its *family*).

**A trap we avoided.** After five wrong passwords the account locks for 15 minutes. But a wrong password throws an exception, and `@Transactional` normally rolls back on exceptions, which would erase the counter. That is why `login` has `noRollbackFor`.

## 5. Follow one request: permissions

```
GET /api/v1/admin/users + Bearer token
  → filter chain    verifies signature, issuer and expiry      bad → 401
  → authorities     read from the token, e.g. USER_READ
  → @PreAuthorize("hasAuthority('USER_READ')")                 missing → 403
  → controller
```

Three layers protect data:

1. **Closed by default.** `anyRequest().authenticated()` means a new endpoint is private even if we forget about it.
2. **Permission** decides whether this *kind* of user may do this *kind* of thing.
3. **Ownership** decides whether it is *their* record. `CustomerService.getProfile` puts the owner in the query, so another customer's id returns 404, the same as an id that does not exist.

Roles group permissions. Endpoints ask for the permission, so a role can change later without touching code. ADMIN cannot approve loans on purpose: this is *separation of duties*.

## 6. Key annotations

| Annotation | What it does |
|---|---|
| `@SpringBootApplication` | Starts everything and scans this package for components |
| `@RestController` | Methods return JSON |
| `@Service`, `@Component` | Spring creates the object and passes it to constructors that need it |
| `@Configuration`, `@Bean` | Create objects Spring cannot build by itself, such as the password encoder |
| `@ConfigurationProperties` | Typed settings. A bad value stops startup |
| `@Entity`, `@Id`, `@Version` | Class mapped to a table, primary key, optimistic lock |
| `@Transactional` | One database transaction around the method |
| `@Query`, `@Modifying`, `@Lock` | Your own query, an update query, `SELECT ... FOR UPDATE` |
| `@PreAuthorize` | Permission check before the method runs |
| `@RestControllerAdvice` | One place that turns exceptions into JSON errors |

## 7. How React will use this (Day 4)

- Keep the access token in memory, not in `localStorage`, where any injected script could read it.
- On page load, call `/refresh`. The browser sends the cookie by itself.
- On a 401, refresh once and repeat the request. Share one refresh between parallel requests, otherwise the second looks like token theft.
- Call `/login` and `/refresh` **without** the old `Authorization` header. Spring rejects an expired token even on public paths.
- Hiding a button is for convenience. The backend check is the security.

## 8. Testing and debugging

- **Unit test** (`CustomerServiceTest`): one class, a fake repository from Mockito, a fixed clock. Milliseconds.
- **Integration test** (`AuthFlowIT`, `RbacIT`): the whole app with a real PostgreSQL in Docker. H2 is avoided because it does not behave like PostgreSQL for locks and JSONB.
- **Architecture test** (`ModuleBoundaryTest`): reads compiled classes and checks who uses whom.

Try this: put a breakpoint in `AuthService.login`, start the app in debug mode and log in with a wrong password. Then look at the result:

```bash
docker compose exec postgres psql -U finedge -c "select email, failed_login_attempts, locked_until from users"
docker compose exec postgres psql -U finedge -c "select action, created_at from audit_logs order by id"
```

| You see | Look at |
|---|---|
| 401 | Token missing, expired or wrongly pasted |
| 403 | Token fine, permission missing. Check the `authorities` claim |
| 404 on a record that exists | You do not own it |
| `Schema-validation: missing column` at startup | Entity and migration disagree |

**Exercise:** add `GET /api/v1/admin/users/{id}`, guarded by `USER_READ`, returning 404 for an unknown id. Write the two tests first.

## 9. Interview questions

**Why BCrypt and not SHA-256 for passwords?** BCrypt is slow on purpose and salts every hash, so guessing stolen hashes is expensive. SHA-256 is fine for our refresh tokens because they are 256 random bits, which nobody can guess.

**Is a JWT encrypted?** No, it is signed. Anyone can read it, but nobody can change it without the key. So it contains an id and permissions, never personal data.

**How do you log someone out with JWT?** We revoke the refresh token. The access token lives for up to 10 more minutes. If that were unacceptable, we could keep a deny-list in Redis, at the cost of a lookup on every request.

**401 or 403?** 401: we do not know who you are. 403: we know, and you may not.

**Why is CSRF protection off?** CSRF abuses credentials the browser sends by itself. Our API uses a header that the browser never adds automatically. The one cookie is `SameSite=Strict` and limited to the auth path.

**Why does `@Transactional` sometimes not work?** Spring wraps the object in a proxy. A call from inside the same class skips the proxy, so no transaction starts.

**What does `@Transactional` roll back on?** Unchecked exceptions by default, not checked ones. `noRollbackFor` and `rollbackFor` change that.

**Optimistic or pessimistic locking?** Optimistic (`@Version`) assumes conflicts are rare and fails the later write. Pessimistic (`FOR UPDATE`) makes others wait. We lock refresh tokens pessimistically, and will do the same for account balances on Day 2.

**What is the N+1 problem?** Loading 20 users and then running one query per user for roles. `@BatchSize` on `User.roles` loads them together.

**Why HS256 and not RS256?** One application both signs and checks, so one shared key is enough. With several services, RS256 is better: they can check tokens with the public key but cannot create them.

**Why a modular monolith?** One transaction, one deployment and simple debugging, with boundaries that a test enforces. We can extract a module when there is a real reason, such as different scaling.
