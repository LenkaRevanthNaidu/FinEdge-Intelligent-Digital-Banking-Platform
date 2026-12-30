# API

All endpoints and who may call them. While the backend runs, Swagger UI at <http://localhost:8080/swagger-ui.html> shows the same with every field. Every permission is checked in the backend. Someone else's record answers 404, so that nobody can find out whether it exists.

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
