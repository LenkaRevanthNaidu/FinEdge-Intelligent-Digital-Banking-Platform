# Code map

Start here instead of reading the whole project. Paths are under `backend/src/main/java/com/finedge/`. Every module has `web/` (controllers), `service/` (rules and transactions) and `domain/` (entities, repositories). Other modules may use only its `api/` package, and `ModuleBoundaryTest` enforces that.

| Module | Main classes | Offers to other modules (`api/`) | Uses |
|---|---|---|---|
| `auth` | `AuthService`, `TokenService`, `UserAdminService`, `AuditTrailService` (audit records with emails), `EmailConfirmationService`, `ConfirmedEmails` (may this address get real mail), `PasswordResetService`, `SecurityConfig` | `AuthEvents`, `UserEmails`, `EmailCodes`, `PasswordResetLinks` | customer |
| `customer` | `CustomerService`, `KycService`, `CustomerAssignmentService` | `CustomerDirectory` (find by id or user, names for a list), `CustomerOnboarding`, `StaffDirectory`, `CustomerEvents` | – |
| `account` | `AccountService`, `AccountSummaryService` (Redis), `AccountLedgerAdapter` | `AccountDirectory` (find, ownership), `AccountPostings` (lock, debit, credit), `AccountFreezing`, `OwnAccounts`, `AccountNumber` | customer |
| `transaction` | `MoneyMovementService` (rules), `TransferOtpService` (one-time codes), `ReversalService` (undoing a transfer), `LedgerService` (entries), `StatementService` (history), `AccountStatementService` and `StatementPdf` (the PDF), `ReconciliationService`, `BeneficiaryService` | `LoanPostings`, `TopUpPostings`, `InterestPostings`, `TransferReversals`, `OwnTransactions`, `TransferHistory`, `TransferCodes`, `TransactionEvents` | account, customer, auth (`UserEmails`) |
| `loan` | `LoanService`, `LoanCollectionService` (due instalments, late fees), `LoanPayments`, `EmiCalculator`, `LoanApplication` | `LoanEvents`, `LoanInstalments`, `LoanCollections`, `OwnLoans` | account, customer, transaction |
| `fraud` | `FraudListener` → `FraudDetectionService` → `FraudScorer`; `FraudInvestigationService` | `FraudEvents` | account, customer, transaction |
| `payment` | `PaymentService` (Razorpay calls, signature, webhook) → `SettlementService` (database), `RazorpayClient`, `RazorpayProperties` (test keys only) | nothing | account, customer, transaction, loan |
| `dayend` | `DayEndService` (closes a day), `SavingsInterestService`, `DayEndScheduler` | nothing | account, customer, transaction, loan |
| `notification` | `NotificationListener` → `NotificationWriter`; `NotificationService`; mails: `EmailListener` → `EmailNotifier` → `EmailComposer` (which mails, texts, and which go to the bank's inbox), `EmailSender` (SMTP) | nothing | events of auth, customer, transaction, loan, fraud; `UserEmails`, `EmailCodes`, `PasswordResetLinks`, `TransferCodes` |
| `assistant` | `AssistantService` → `PolicyIndex` (embeddings, pgvector) → `AnswerWriter` (LLM, source check); `PolicyLibrary` (documents to chunks), `SmallTalk` (replies to "hi" and "thanks"), `AccountTools` (own balance, transactions, EMI), `ConversationStore`, `AssistantConfig` | nothing | `OwnAccounts`, `OwnTransactions`, `OwnLoans` |
| `common` | see below; `MailProperties` (mail server, test inbox, bank inbox) | everything | – |

`common`: `ApiException` (status, code, message) with `GlobalExceptionHandler`; `AuditService.record` and `.search`; `CurrentUser.id` and `.has`; `PageResponse`; `messaging/` with `EventOutbox.add`, `OutboxRelay`, `EventReader`, `ProcessedEvents`; `config/` with money as JSON text, clock, cache and OpenAPI; `money/Rupees` for money as text; `calendar/BankCalendar` with the bank's own date.

## Where to find things

| Looking for | Go to |
|---|---|
| All endpoints and who may call them | `docs/API.md`, or Swagger UI while the app runs |
| Limits, one-time code rules, loan products, late fee, savings rate, fraud points, cache time, mail settings | `backend/src/main/resources/application.yml` |
| Policy texts of the AI assistant | `backend/src/main/resources/policies/`, numbers come from `application.yml` |
| Tables | `backend/src/main/resources/db/migration/`, V1 to V24 |
| Permissions and roles | Migration V1, later ones in V5, V6, V12, V14 and V15 |
| Test helpers | `AbstractIT` (login, staff, KYC, `eventually`), `BankingIT` (`holder("100.00")` is a verified customer with money, `transfer` types the one-time code by itself), `FakeRazorpay`, `FakeLlm`, `MAILPIT` (a real test inbox) |
| Unit tests with Mockito, no Docker needed | `MoneyMovementServiceTest`, `LoanServiceTest`, `CustomerServiceTest`, `AnswerWriterTest`, `EmailNotifierTest`; explained in `docs/MOCKITO-LESSON.md` |

## The website

Paths are under `frontend/src/`.

| Looking for | Go to |
|---|---|
| Which page belongs to which role, and the sidebar | `routes.jsx` |
| Requests, tokens, refresh, errors | `api/client.js` |
| Loading data, sending changes, forms | `lib/useApi.js`, `lib/useAction.js`, `lib/useForm.js` |
| Money, dates, labels, amount check | `lib/format.js` |
| Same key when a transfer is retried | `lib/idempotency.js` |
| Confirming the email, forgotten password | `pages/customer/EmailConfirmation.jsx`, `pages/ForgotPasswordPage.jsx`, `pages/ResetPasswordPage.jsx` |
| One-time code step of a transfer | `pages/customer/OtpStep.jsx` |
| Saving a file from the backend, such as the PDF statement | `lib/saveFile.js`, `pages/customer/StatementDialog.jsx` |
| Razorpay's payment window, and one payment from start to end | `lib/razorpay.js`, `lib/onlinePayment.js` |
| Chat button, chat window, conversation | `chat/`, placed in `components/Layout.jsx` |
| Buttons, cards, tables, dialogs, badges | `components/ui.jsx`, look in `styles.css` |
| Menu groups, top bar, footer | `routes.jsx` (`group`), `components/Layout.jsx`, `components/Footer.jsx` |
| Pages | `pages/<role>/` |

A new page needs one file in `pages/` and one line in `routes.jsx`.

## Docker

| Looking for | Go to |
|---|---|
| Which containers run, ports, memory limits, addresses between containers | `docker-compose.yml`, the profile `app` holds backend and frontend |
| How the images are built, Java's memory settings | `backend/Dockerfile`, `frontend/Dockerfile` |
| Tests on GitHub, publishing the images after a merge | `.github/workflows/ci.yml` |
| What SonarQube scans | `sonar-project.properties` |
| Running the published images instead of building | `docker-compose.published.yml` |
| Website files, passing `/api` on, upload size | `frontend/nginx.conf.template` |
| Kubernetes: copies, memory, disks, which image version | `deploy/helm/finedge/values.yaml` and `Chart.yaml`, one file per program in `templates/` |

## Rules every change follows

- Money is `BigDecimal`, moves only through `LedgerService`, and is text in JSON.
- Ownership is checked in the service. Someone else's id gives 404.
- Due dates use `BankCalendar.today()`, which can be ahead of the real date. Timestamps use the `Clock`.
- A business error is an `ApiException` with a stable `code`.
- An event is added to the outbox inside the business transaction. Consumers call `ProcessedEvents.markFirstTime` first.
- The website never calculates money. It shows what the backend sends.
- With a real mail server, mail goes only to confirmed addresses, except the confirmation code itself. No mail contains a password or a whole account number.
- A new module goes into the `MODULES` list in `ModuleBoundaryTest`.

## Good to know

- Login answers `{accessToken}` and sets the refresh token as an HttpOnly cookie for `/api/v1/auth`. The access token lives for 10 minutes.
- Errors are JSON with `status`, `detail`, `code` and, for forms, `errors[].field`.
- Lists are `{items, page, size, totalItems, totalPages}`.
- CORS is not set up. Vite passes `/api` on (`frontend/vite.config.js`).
- The AI assistant's tools only read, take no parameters, use the logged-in user, and return their text straight to the customer (`returnDirect`). Keep all four rules for a new tool.
