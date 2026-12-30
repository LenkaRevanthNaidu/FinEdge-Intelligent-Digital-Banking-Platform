# Email lesson: mails after a login and when money moves

Written for someone who knows Laravel. Backend paths are under `backend/src/main/java/com/finedge/`.

## 1. What we built and why

| What happens | Who gets a mail |
|---|---|
| A customer logs in with the password | The customer: *New login to your FinEdge account* |
| A transfer | The sender: *debited*. The receiver: *credited* |
| A transfer between own accounts | One mail, because it is the same person |
| The bank returns a transfer | The sender: *credited*. The receiver: *debited* |
| Cash deposit, Razorpay top-up, savings interest | The customer: *credited* |

Each mail about money has the amount, the last 4 digits of the account, the time in India and the reference. It never has a password, a one-time code or a whole account number. A mail can be read by others, so it says only what is needed.

Staff logins and loan payments cause no mail. Loan payments still give a message inside the app.

## 2. See it work with the test inbox

**Mailpit** is a small mail server for developers, the same one that Laravel Sail uses. It takes every mail, shows it in the browser and passes nothing on.

1. `docker compose up -d --wait postgres kafka mailpit`. Kafka is needed, because the mails travel through it.
2. Start the backend. The log says `Mails go to the test inbox`.
3. Open <http://localhost:8025>, then log in to FinEdge as a customer. The mail arrives after about a second.
4. Send money to another customer. Two mails arrive.

`MAIL_ENABLED=false` in `.env` switches mails off.

## 3. Real mails with your Gmail

Google does not accept your normal password from a program. You make an **app password**: 16 letters that work only for mail and that you can delete at any time.

1. Turn on 2-Step Verification in your Google account. App passwords do not exist without it.
2. Open <https://myaccount.google.com/apppasswords>, type the name `FinEdge` and copy the password.
3. Put these three lines in `.env`, without quotes. Never put the password in a chat or in Git.

```
MAIL_HOST=smtp.gmail.com
MAIL_USERNAME=your.address@gmail.com
MAIL_PASSWORD=the app password
```

4. Restart the backend. The log says `Real mails go through smtp.gmail.com to customers who confirmed their address`.
5. Log in as a customer with an address that you own, open **Profile and KYC**, and type the code from the mail.

**Both sides in one inbox:** Gmail delivers `your.address+ravi@gmail.com` to `your.address@gmail.com`. Register one FinEdge customer with each address, confirm both, and you get the debit and the credit mail.

With only the name and password, and no `MAIL_HOST`, mails still go to Mailpit and the password is not used.

## 4. Confirm the address first, the most important rule

Anybody can type any address at registration. Our test customers have invented ones such as `customer@gmail.com`, and **somebody real may own them.** So a new customer first gets one mail with a 6-digit code. Only after typing it on the profile page do they get the other mails. Banking works without it.

| Danger | What stops it |
|---|---|
| Mails about money reach a stranger | With a real mail server, `EmailNotifier` skips every address that is not confirmed |
| Somebody uses FinEdge to flood a stranger's inbox | One code a minute, 3 a day per customer, 100 a day for all together |
| Guessing the code | 5 tries per code, counted under a lock on the user's row |
| The code is read in Kafka or the database | The event holds only an id. The code is made when the mail is sent, and only its BCrypt hash is stored |

The test inbox shows all mails, also those to unconfirmed addresses. Follow it in `EmailConfirmationService`. Laravel has the same idea: `MustVerifyEmail`.

## 5. Follow one transfer

```
MoneyMovementService        money moves, TransferCompleted goes into the outbox: one transaction
OutboxRelay                 sends the event to Kafka
EmailListener               its own consumer group, finedge-emails
  → EmailNotifier           too old? confirmed? already sent?
      → EmailComposer       one event becomes two mails
      → UserEmails          asks the auth module for the address
      → EmailSender         SMTP to Mailpit or Gmail
```

The transfer is finished before the first mail starts. If the mail server is down, the event goes to the retry topic. It is tried again 4 times, 30 seconds apart, and then waits in the dead-letter topic `.email-dlt`.

## 6. Four decisions worth explaining

| Problem | Solution |
|---|---|
| The debit mail works and the credit mail fails. The retry would send the debit mail twice | Each mail has its own mark in `processed_events` and its own transaction. Only the failed one is repeated |
| A new consumer group starts with the **oldest** event in Kafka, so everybody would get mails about last week | Events older than 24 hours cause no mail (`max-age`) |
| Spring Boot checks the mail server for `/actuator/health`. Mailpit stops, the bank counts as ill, and Kubernetes takes it out of service | We create `JavaMailSenderImpl` ourselves inside `EmailSender`, so this check does not exist. The bank is healthy without mails |
| The event would carry an email address through Kafka and keep it there for days | The event has only the user's id. The address is read when the mail is sent |

One gap remains: if the server stops after Gmail took the mail and before the mark is saved, the mail is sent twice. SMTP cannot take part in a database transaction. This is "at least once", and one mail too many is better than one too few.

## 7. Laravel to Spring

| Laravel | Here |
|---|---|
| `Mail::to($user)->queue(new MoneyDebited)` | An event in the outbox, then `EmailListener` |
| Queue worker, `php artisan queue:work` | The consumer group `finedge-emails` inside the backend |
| `$tries`, `$backoff`, `failed_jobs` | `@RetryableTopic(attempts, backoff)`, the dead-letter topic |
| Mailable and Blade view | `EmailComposer` and `EmailMessage` |
| `MAIL_HOST`, `MAIL_USERNAME` in `.env` | The same names, read by `MailProperties` |
| `Mail::alwaysTo()` for test systems | Mailpit, and no mail to unconfirmed addresses |
| `MustVerifyEmail`, the `verified` middleware | `EmailConfirmationService` |
| `Mail::fake()` | Mockito in `EmailNotifierTest`, a real Mailpit in `EmailIT` |

## 8. Interview questions

**Why not send the mail inside the transfer?** A mail server can take seconds or be down. The customer would wait, and an exception could undo the transfer. A mail also cannot be rolled back: if the transfer fails after the mail, the customer reads about money that never moved.

**How do you stop duplicate mails?** Kafka delivers at least once. Before a mail is sent, its event id and kind are saved under a unique key. A repeat finds the key and does nothing. If sending fails, the key is rolled back, so the retry can work.

**Why a second consumer group and not the one for notifications?** Then a slow mail server would also delay the messages inside the app. Each group reads at its own speed and has its own retries.

**How is the connection to Gmail protected?** Port 587 starts unencrypted and switches to TLS with STARTTLS. We set `starttls.required`, so without TLS the app stops before it sends the password. It also checks that the certificate belongs to that server.

**What would a real bank change?** It would use a mail service such as Amazon SES with its own domain, set up SPF, DKIM and DMARC so that others cannot fake its mails, handle bounces, and let customers choose some of the mails. Gmail is for small numbers only, about 500 a day.

**Why no link in the mail?** Fake bank mails live from links to fake login pages. If the real bank never sends one, customers can learn to distrust them.

## 9. What was tested

- Automatic tests with a real Kafka and a real Mailpit: login, wrong password, staff login, debit and credit, and a mail server that refuses mails for a while.
- The running app, with Mailpit stopped and started again, and with Kafka, Redis and Mailpit off.
- The path for a real mail server, against an imitation of Gmail that demands TLS and a password.
- **Not tested: Gmail itself.** That needs your own app password.

## 10. If no mail arrives

| What you see | What to do |
|---|---|
| Nothing in Mailpit, and Kafka is off | `docker compose up -d --wait kafka mailpit`. Waiting events younger than 24 hours are then sent |
| Log: `the email address is not confirmed` | Confirm it on the profile page |
| Log: `A mail could not be sent` | Is Mailpit running? With Gmail, the app password may be wrong or deleted |
| Gmail says it was sent | Look in the spam folder |
