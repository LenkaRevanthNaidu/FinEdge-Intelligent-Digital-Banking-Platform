# Email lesson: mails after a login and when money moves

Written for someone who knows Laravel. Backend paths are under `backend/src/main/java/com/finedge/`.

## 1. What we built and why

| What happens | Who gets a mail |
|---|---|
| A customer logs in with the password | The customer: *New login to your FinEdge account* |
| A transfer | The sender: *debited*. The receiver: *credited* |
| A transfer between own accounts | One mail, because it is the same person |
| The bank returns a transfer | The sender: *credited*. The receiver: *debited* |
| A forgotten password | The user: a link to choose a new one, then *password was changed* |
| A risky transfer | The sender: the one-time code, if the address is confirmed |
| Cash deposit, Razorpay top-up, savings interest | The customer: *credited* |
| A transfer is flagged as suspicious | The bank's inbox: who sent how much to whom, and why |
| A customer sends KYC documents | The bank's inbox: the name only, no identity number |
| An admin, employee, loan officer or fraud analyst logs in | The bank's inbox: which login and role |

Each mail about money has the amount, the last 4 digits of the account, the time in India and the reference. No mail has a password or a whole account number, and a code is never in the subject. A mail can be read by others, so it says only what is needed.

The bank's inbox is `BANK_ALERT_EMAIL` in `.env`. Without it, the last three mails do not exist. Loan payments and decisions about KYC, loans and frozen accounts cause no mail, only a message inside the app.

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

## 5. A demo with a dummy address

An invented address has no inbox, so its code can never be read. For a demo, the card on the profile page has a second button, **Show code on screen (demo)**. The customer types the code, and the profile says *confirmed for the demo only*.

The step can be shown, but **a code on the screen proves nothing about the address.** So the database remembers how each address was confirmed, in `users.email_confirmed_by`:

| Value | The code came | Real mails? |
|---|---|---|
| `MAIL` | through a real mail server | Yes |
| `TEST_INBOX` | through Mailpit | No. With Mailpit, nothing is real anyway |
| `SCREEN` | on the page | No. The transfer code also stays on the screen |

`TEST_INBOX` closes a hole. You confirm `customer@gmail.com` in Mailpit today and switch to Gmail tomorrow. Without this value, a stranger would get the bank mails. Everybody who confirmed before this change counts as `TEST_INBOX`, because nobody had written down the way. **So after switching to Gmail, confirm once more on the profile page.**

A customer with a demo confirmation can still ask for a real code and then gets the mails. `ConfirmedEmails` is the one place with this rule.

`EMAIL_SHOW_CODE=false` in `.env` removes the button for a real system, and the backend refuses the request too. Addresses that are reserved for examples, such as `@example.com`, never get real mail, not even a code.

## 6. The bank's own inbox

```
BANK_ALERT_EMAIL=the.bank@gmail.com
```

It needs no confirmation, because only the owner of the server can write in `.env`. Try all three:

| Mail | How to cause it |
|---|---|
| Staff login | Log in as admin, employee, loan officer or fraud analyst |
| New KYC documents | A customer without KYC sends the form on **Profile and KYC** |
| Suspicious transfer | Send ₹50,000 or more to another customer. It needs the one-time code |

The events are `StaffLoggedIn`, `KycSubmitted` and `FraudAlertRaised`. `KycSubmitted` holds only ids. The mails have no link and no whole account number, and the details stay behind the login.

## 7. Forgot password

```
POST /auth/password-reset           always 202, for a known and an unknown address
  → mail with .../reset-password#token=…
POST /auth/password-reset/confirm   token and new password → 204
```

| Danger | What stops it |
|---|---|
| Somebody finds out who has an account | The answer is the same for every address |
| The link is guessed | The token is 256 random bits. The database holds only its SHA-256 hash |
| The link is used twice, or two at the same moment | One atomic `UPDATE ... where used_at is null`. Only one request can change the row |
| An old link lies in the inbox | It works for 30 minutes, and one used link ends all others |
| The token gets into log files | It stands behind the `#`, and browsers never send that part to a server |
| A thief is still logged in | All refresh tokens end. An access token can still live for up to 10 minutes |
| Somebody floods an inbox | 3 links an hour per user. More are ignored without saying so |

The link goes only to a **confirmed** address. Who never confirmed it cannot reset the password. The test inbox shows it for every address. `WEBSITE_URL` in `.env` is the start of the link. With `localhost` it opens only on your PC, not on your phone.

The code is in `PasswordResetService`.

## 8. The transfer code by mail

Until now the page showed the one-time code itself, which proves nothing. Now it goes to the confirmed address, and the page only says where. Customers without a confirmed address still see the simulated SMS, so that the test logins keep working.

The mail names the amount and the receiver, so the customer notices when somebody changed the transfer.

**An honest weakness:** the reset link and the transfer code go to the same inbox. Whoever controls the inbox controls both. A real bank sends the code to another place, such as its app on a registered phone, and blocks large transfers for a day after a password reset.

**Kafka must run**, because this code travels through it. Without Kafka, a customer with a confirmed address gets no code and cannot make a risky transfer.

## 9. Follow one transfer

```
MoneyMovementService        money moves, TransferCompleted goes into the outbox: one transaction
OutboxRelay                 sends the event to Kafka
EmailListener               its own consumer group, finedge-emails
  → EmailNotifier           too old? confirmed? reserved? already sent?
      → EmailComposer       one event becomes two mails
      → UserEmails          asks the auth module for the address
      → EmailSender         SMTP to Mailpit or Gmail
```

The transfer is finished before the first mail starts. If the mail server is down, the event goes to the retry topic. It is tried again 4 times, 30 seconds apart, and then waits in the dead-letter topic `.email-dlt`.

## 10. Four decisions worth explaining

| Problem | Solution |
|---|---|
| The debit mail works and the credit mail fails. The retry would send the debit mail twice | Each mail has its own mark in `processed_events` and its own transaction. Only the failed one is repeated |
| A new consumer group starts with the **oldest** event in Kafka, so everybody would get mails about last week | Events older than 24 hours cause no mail (`max-age`) |
| Spring Boot checks the mail server for `/actuator/health`. Mailpit stops, the bank counts as ill, and Kubernetes takes it out of service | We create `JavaMailSenderImpl` ourselves inside `EmailSender`, so this check does not exist. The bank is healthy without mails |
| The event would carry an email address through Kafka and keep it there for days | The event has only the user's id. The address is read when the mail is sent |

One gap remains: if the server stops after Gmail took the mail and before the mark is saved, the mail is sent twice. SMTP cannot take part in a database transaction. This is "at least once", and one mail too many is better than one too few.

## 11. Laravel to Spring

| Laravel | Here |
|---|---|
| `Mail::to($user)->queue(new MoneyDebited)` | An event in the outbox, then `EmailListener` |
| Queue worker, `php artisan queue:work` | The consumer group `finedge-emails` inside the backend |
| `$tries`, `$backoff`, `failed_jobs` | `@RetryableTopic(attempts, backoff)`, the dead-letter topic |
| Mailable and Blade view | `EmailComposer` and `EmailMessage` |
| `MAIL_HOST`, `MAIL_USERNAME` in `.env` | The same names, read by `MailProperties` |
| `Mail::alwaysTo()` for test systems | Mailpit, and no mail to unconfirmed addresses |
| `MustVerifyEmail`, the `verified` middleware | `EmailConfirmationService` |
| `Password::sendResetLink()`, `Password::reset()`, `password_reset_tokens` | `PasswordResetService`, `password_resets` |
| `Mail::fake()` | Mockito in `EmailNotifierTest`, a real Mailpit in `EmailIT` |

## 12. Interview questions

**Why not send the mail inside the transfer?** A mail server can take seconds or be down. The customer would wait, and an exception could undo the transfer. A mail also cannot be rolled back: if the transfer fails after the mail, the customer reads about money that never moved.

**How do you stop duplicate mails?** Kafka delivers at least once. Before a mail is sent, its event id and kind are saved under a unique key. A repeat finds the key and does nothing. If sending fails, the key is rolled back, so the retry can work.

**Why a second consumer group and not the one for notifications?** Then a slow mail server would also delay the messages inside the app. Each group reads at its own speed and has its own retries.

**How is the connection to Gmail protected?** Port 587 starts unencrypted and switches to TLS with STARTTLS. We set `starttls.required`, so without TLS the app stops before it sends the password. It also checks that the certificate belongs to that server.

**What would a real bank change?** It would use a mail service such as Amazon SES with its own domain, set up SPF, DKIM and DMARC so that others cannot fake its mails, handle bounces, and let customers choose some of the mails. Gmail is for small numbers only, about 500 a day.

**You show the code on the screen. Is that not useless?** For proving the address, yes, and the program knows it. It is only for demos: the address is marked, gets no real mail, and a setting switches it off. Real mails need a code that reached the inbox.

**How do you build "forgot password" safely?** Same answer for every address, a long random token, only its hash in the database, a short life, one use, and all sessions end afterwards. A second mail tells the owner that the password was changed.

**Why SHA-256 for the token and BCrypt for the 6-digit code?** Nobody can try 2²⁵⁶ tokens, so a fast hash is enough, and it can be found with an index. A code has only a million values, so a thief with the database could try them all. BCrypt slows that down.

**Why is there no link in the mails about logins and money?** Fake bank mails live from links to fake login pages. FinEdge sends a link only when the customer just asked for one.

## 13. What was tested

- Automatic tests with a real Kafka and a real Mailpit: login, wrong password, debit and credit, the three mails to the bank's inbox, a demo confirmation, and a mail server that refuses mails for a while.
- Confirming an address, wrong codes, parallel guesses, a reset link used by 4 requests at once, and a transfer with the code from the mail.
- In a browser: register, confirm, forgot password, new password, log in.
- The running app, with Mailpit stopped and started again, and with Kafka, Redis and Mailpit off.
- The path for a real mail server, against an imitation of Gmail that demands TLS and a password.
- Gmail itself: mails arrived on the author's PC and from the live demo, tried by hand. **No automatic test uses Gmail**, and not every kind of mail was checked there.

## 14. If no mail arrives

| What you see | What to do |
|---|---|
| Nothing in Mailpit, and Kafka is off | `docker compose up -d --wait kafka mailpit`. Waiting events younger than 24 hours are then sent |
| Log: `the email address is not confirmed` | Confirm it on the profile page |
| Log: `A mail could not be sent` | Is Mailpit running? With Gmail, the app password may be wrong or deleted |
| Gmail says it was sent | Look in the spam folder |
