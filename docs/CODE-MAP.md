# Code map

Start here instead of reading the whole project. Paths are under `backend/src/main/java/com/finedge/`. Every module has `web/` (controllers), `service/` (rules and transactions) and `domain/` (entities, repositories). Other modules may use only its `api/` package, and `ModuleBoundaryTest` enforces that.

| Module | Main classes | Offers to other modules (`api/`) | Uses |
|---|---|---|---|
| `auth` | `AuthService`, `TokenService`, `UserAdminService`, `SecurityConfig` | nothing | customer |
| `customer` | `CustomerService`, `KycService`, `CustomerAssignmentService` | `CustomerDirectory` (find by id or user), `CustomerOnboarding`, `StaffDirectory` | – |
| `account` | `AccountService`, `AccountSummaryService` (Redis), `AccountLedgerAdapter` | `AccountDirectory` (find, ownership), `AccountPostings` (lock, debit, credit), `AccountFreezing`, `AccountNumber` | customer |
| `transaction` | `MoneyMovementService` (rules), `LedgerService` (entries), `StatementService`, `ReconciliationService`, `BeneficiaryService` | `LoanPostings`, `TransferHistory`, `TransactionEvents` | account, customer |
| `loan` | `LoanService`, `EmiCalculator`, `LoanApplication` | `LoanEvents` | account, customer, transaction |
| `fraud` | `FraudListener` → `FraudDetectionService` → `FraudScorer`; `FraudInvestigationService` | `FraudEvents` | account, customer, transaction |
| `notification` | `NotificationListener` → `NotificationWriter`; `NotificationService` | nothing | events of transaction, loan, fraud |
| `common` | see below | everything | – |

`common`: `ApiException` (status, code, message) with `GlobalExceptionHandler`; `AuditService.record`; `CurrentUser.id` and `.has`; `PageResponse`; `messaging/` with `EventOutbox.add`, `OutboxRelay`, `EventReader`, `ProcessedEvents`; `config/` with money as JSON text, clock, cache and OpenAPI.

## Where to find things

| Looking for | Go to |
|---|---|
| All endpoints and who may call them | `README.md`, section *API so far*, or Swagger UI while the app runs |
| Limits, loan products, fraud points, cache time | `backend/src/main/resources/application.yml` |
| Tables | `backend/src/main/resources/db/migration/`, V1 to V11 |
| Permissions and roles | Migration V1, later ones in V5 and V6 |
| Test helpers | `AbstractIT` (login, staff, KYC, `eventually`), `BankingIT` (`holder("100.00")` is a verified customer with money) |

## Rules every change follows

- Money is `BigDecimal`, moves only through `LedgerService`, and is text in JSON.
- Ownership is checked in the service. Someone else's id gives 404.
- A business error is an `ApiException` with a stable `code`.
- An event is added to the outbox inside the business transaction. Consumers call `ProcessedEvents.markFirstTime` first.
- A new module goes into the `MODULES` list in `ModuleBoundaryTest`.

## For Day 4

- Login answers `{accessToken}` and sets the refresh token as an HttpOnly cookie for `/api/v1/auth`. The access token lives for 10 minutes.
- Errors are JSON with `status`, `detail`, `code` and, for forms, `errors[].field`.
- Lists are `{items, page, size, totalItems, totalPages}`.
- CORS is not set up. Use the Vite proxy for `/api`.
- The permission `CHAT_USE` exists. `pgvector` is in the database image, but no migration has enabled the extension yet.
