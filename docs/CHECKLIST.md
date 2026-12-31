# Five-day checklist

`[x]` means built **and** tested. Each day ends with something that runs.

## Day 1 – Foundation and security
- [x] Maven project, Spring Boot, module folders and a test that guards module boundaries
- [x] PostgreSQL with pgvector in Docker Compose, Flyway migrations
- [x] Users, roles, permissions, customers, refresh tokens and audit logs
- [x] Registration, login, refresh rotation, logout, lockout after 5 wrong passwords
- [x] Five roles, permission checks, profile ownership check, staff management
- [x] 29 automated tests, Swagger UI

## Day 2 – Core banking (most important day)
- [x] KYC submission, document upload, employee assignment and review
- [x] Savings and current accounts, freeze and unfreeze
- [x] Beneficiaries, simulated cash deposits
- [x] Transfers: limits, idempotency key, row locks, balanced ledger entries
- [x] Concurrency tests that prove money is never created or lost
- [x] Transaction history, reconciliation check, Postman collection

## Day 3 – Loans and events
- [x] Loan application, eligibility, EMI, approval, repayment schedule
- [x] Kafka with an outbox table, retries and dead-letter topics
- [x] Fraud rules, risk score, alerts and investigation
- [x] Notifications from events
- [x] Redis summaries with TTL and invalidation

## Day 4 – React and AI
- [x] Login, registration, layout and customer pages
- [x] Staff pages: KYC, customers, loans, fraud, users, reports
- [x] Bank-style look for every page: top bar, grouped menu, new dashboard, phone statement
- [x] Policy documents, chunking, embeddings, search, cited answers, conversation history
- [x] Tests that the assistant cannot act or show another customer's data
- [x] Own balance, latest transactions and next EMI through read-only tools; Java writes the answer, so the LLM never sees it
- [x] Quality test with 20 known questions and a score
- [x] Chat button and window on every customer page

## Extra – Payments
- [x] "Add money" with Razorpay test mode: orders, signature check, webhook, ledger, page. Tested with a stand-in, and with a completed test payment on the live demo
- [x] Loan instalments through Razorpay, beside paying from an account. Tested with the same stand-in
- [ ] One payment with real Razorpay test keys

## Extra – Daily bank job
- [x] Closing bank days: savings interest, automatic instalment collection, overdue mark, late fee
- [x] Admin page that closes days ahead of time, so the job can be seen working

## Extra – Reversals
- [x] Return a confirmed fraud (analyst) or a wrong transfer (assigned employee) with opposite ledger entries, also in parts
- [x] Buttons on the fraud alert and in the customer's transactions, notifications for both customers

## Extra – One-time codes
- [x] Simulated OTP before a large transfer or one to a new beneficiary: tied to one transfer, 5 minutes, 3 tries, 5 codes per 15 minutes
- [x] Code step on the transfer page, with the "SMS" on the screen

## Extra – Audit page
- [x] Read-only search of the audit records for the administrator: by person, action, record and date
- [x] Page with links from a user to what they did, and from a record to its whole story

## Extra – PDF statement
- [x] A customer picks an account and dates and downloads the statement as a PDF ([lesson](STATEMENT-LESSON.md))

## Day 5 – Delivery
- [x] Dockerfiles, full Compose stack ([lesson](DOCKER-LESSON.md))
- [x] GitHub Actions: tests, website checks and Docker images on every pull request ([lesson](CI-LESSON.md))
- [x] Continuous delivery: tested images published to GitHub's registry after every merge ([lesson](CD-LESSON.md))
- [x] SonarQube: scan of the whole repository with test coverage, 6 of 29 findings repaired ([lesson](SONARQUBE-LESSON.md)). SonarQube Cloud starts once the `SONAR_TOKEN` secret exists
- [x] Helm chart for Kubernetes, run on Kind: crash, update, rollback and reinstall tested ([lesson](KUBERNETES-LESSON.md))
- [x] AWS design, prices and steps ([lesson](AWS-LESSON.md)). Fitted to the Sydney free-plan account
- [x] Live demo at <https://finedge-revanth.duckdns.org>: one EC2 server with Docker Compose, IAM role, Session Manager, security group, Elastic IP, and Caddy for HTTPS. The Groq assistant, Razorpay test payments and Gmail login mails work there
- [x] First database backup from the server to S3, by hand
- [x] Mails after a login and when money moves, through Kafka, only to addresses that the customer confirmed with a code ([lesson](EMAIL-LESSON.md))
- [x] Mails to the bank's own inbox: suspicious transfer, new KYC documents, staff login
- [x] Demo: confirming a dummy address with a code on the screen, without real mails to it
- [x] Forgot password: a link by mail, once, for a short time
- [x] Transfer code by mail for customers with a confirmed address
- [x] Final README and [interview notes](INTERVIEW-NOTES.md)

## Planned, not finished
- [ ] AWS: CloudWatch alarm with SNS email, a test restore of a backup, backups every night by themselves
- [ ] Safety changes for the public demo, such as limits on login and sign-up

## Cut first if time runs out
Charts, role-editing screens, SNS/SQS code. **Never cut:** ledger correctness, permission checks, transfer tests.

## Known gaps
- An administrator chooses a role when adding staff. Roles and permissions cannot be edited.
- The assistant answered with sources through a real Groq key, but the 20-question quality test ran only on the same model hosted by us, not on Groq.
- The assistant can name the right source and still read it wrongly, above all with a small model. The source is shown so that the customer can check.
- The assistant hides numbers and emails in a question, but not names or addresses. It does not calculate an EMI.
- The full browser walk through all five roles was run by script on 28 Dec 2026, but that script is not in the repository.
- The application cannot change audit records, but someone with the database password still can.
- Reading the audit records is not recorded itself.
- An access token keeps working for up to 10 minutes after logout or after an account is disabled.
- Registration says when an email is taken. A production bank would confirm by email instead.
- There is no per-IP rate limit. A user who never confirmed the email address cannot reset a forgotten password, and staff have no page to confirm theirs.
- A refund made in Razorpay's dashboard does not take the money back out of the FinEdge account.
- An order that was never paid stays pending in the customer's list.
- An unfinished instalment order is tied to the Razorpay account that created it. After changing to keys of another Razorpay account, pay that instalment from a FinEdge account.
- Every top-up locks the one Razorpay account, so they run one at a time.
- KYC identity numbers and files are stored unencrypted, and files are not scanned for viruses. Use invented data only.
- Accounts cannot be closed.
- The PDF statement has no letters outside Western Europe (Hindi becomes `?`), no password and no digital signature. Downloads are not recorded in the audit records.
- A reversal takes only what the receiver still has. Money that the receiver already passed on is not followed to the next account, and the bank does not pay the difference.
- Confirming fraud freezes the sender's account, not the receiver's. Until the analyst returns the money, the receiver can still spend it.
- The receiver's consent to a reversal is a tick by the employee. The receiver does not confirm it in the app.
- Only transfers can be reversed, not deposits, loan payments or top-ups.
- Every cash deposit locks the one cash account, and every loan payment the one loan account, so they run one at a time.
- Loan income is declared by the customer and not checked. There is no early repayment.
- The loan account mixes principal and interest. Real books would post interest to an income account.
- The daily job collects a whole instalment or nothing. It takes no part payments, and loans are not marked as bad debt after 90 days.
- Savings interest has no tax deduction (TDS). If the job catches up after a month end, the days it missed do not yet earn interest on the interest paid for that month.
- Days closed ahead of time cannot be taken back. Set `DAY_END_SIMULATION=false` to switch this off.
- Without a confirmed email address, the one-time code is shown on the same screen as the transfer, so it proves nothing about who is there.
- The reset link and the transfer code go to the same inbox, so whoever controls it controls both.
- Without Kafka, a customer with a confirmed address gets no transfer code.
- Several transfers below 25,000 to a known beneficiary need no code. Only the daily limit and the fraud rules watch their total.
- Old one-time code rows are never deleted.
- Fraud rules look at a transfer after it is made. Only the one-time code comes before it. Quick transfers after the fifth each raise their own alert.
- A bank employee can unfreeze an account that a fraud analyst froze.
- Dead-letter messages are logged and kept in Kafka, but there is no screen to send them again.
- The automatic tests send mails to Mailpit. Real Gmail was tried by hand on the PC and on the live demo, not for every kind of mail. Loan payments and KYC or loan decisions cause no mail.
- The code on the screen (`EMAIL_SHOW_CODE`) is on by default for demos. A real system must set it to `false`.
- A mail can arrive twice if the server stops between sending it and saving that it was sent.
- Old outbox and processed-event rows are never deleted.
- Kafka and Redis have no password. Compose opens their ports to this computer only.
- The Helm chart runs one PostgreSQL and one Kafka without copies or backups, and has no public address with HTTPS.
