# Interview notes

How to talk about FinEdge. Read sections 1 to 4 before every interview. The lessons hold the details, so this page only links to them.

**One rule:** say only what you can show or explain. "I have not done that yet, but this is how I would start" is a good answer. A claim that breaks at the next question is not.

## 1. The project in 30 seconds

> "FinEdge is a simulated digital bank that I built to move from Laravel to Java. The backend is Spring Boot with PostgreSQL, the website is React. Customers can transfer money, take loans and ask an AI assistant. The part I care about most is the transfer: it stays correct when requests arrive twice or at the same time, and I have tests that prove it."

Then stop. Let the interviewer choose what to ask.

## 2. The project in 2 minutes

Draw this while you speak:

```
React ──REST + JWT──▶ Spring Boot (10 modules) ──▶ PostgreSQL + pgvector
                          │        │         └────▶ Redis (summaries, 60 seconds)
                          │        └── outbox ────▶ Kafka ──▶ fraud, notifications, mails
                          └── question + policy text ──▶ LLM (Groq or Ollama)
```

1. **Shape.** "It is one application with ten modules. A module may use only the public package of another one, and a test checks that."
2. **Money.** "A transfer locks both accounts, checks the rules, and writes a debit and a credit. All of it is one database transaction."
3. **Events.** "The transfer also saves an event in the same transaction. A relay sends it to Kafka. Fraud, notifications and mails each read it in their own consumer group."
4. **AI.** "The assistant searches policy texts by meaning, gives them to the LLM and shows the source. It can read the customer's own balance but cannot change anything."
5. **Delivery.** "GitHub Actions tests every pull request with real PostgreSQL and Kafka and publishes Docker images. There is a Helm chart, tested on a local cluster."

## 3. Five stories to know well

Tell each one as **problem, solution, proof**. Open the file once before the interview and follow the code from top to bottom.

### Story 1: a transfer that never loses money

- **Problem.** Two transfers read the same balance of ₹100 and both spend it. Or the network fails, the app sends the request again, and the customer pays twice.
- **Solution.** Lock both account rows with `SELECT ... FOR UPDATE`, always in the same order, so two crossing transfers cannot wait for each other forever. After the lock, look for the idempotency key. If it exists, return the first receipt.
- **Proof.** `TransferIT` sends parallel requests: `parallelSpendingCannotOverdraw`, `parallelCopiesOfOneRequestPayOnce`, `transfersInBothDirectionsAtOnceAllFinishAndKeepTheTotal`.
- **Code.** [`MoneyMovementService.transfer`](../backend/src/main/java/com/finedge/transaction/service/MoneyMovementService.java), then [`LedgerService.post`](../backend/src/main/java/com/finedge/transaction/service/LedgerService.java).
- **Next question.** "What if Java has a bug?" PostgreSQL refuses an overdraft, an unbalanced transaction and changes to old entries. See [lesson 2](DAY-2-LESSON.md).

### Story 2: an event that is never lost

- **Problem.** The database and Kafka cannot commit together. Send before the commit, and you may announce a transfer that never happened. Send after it, and a crash in between loses the event.
- **Solution.** The transactional outbox. The event is a row, saved with the transfer. A relay sends waiting rows every half second. A crash can cause a repeat, so consumers remember the event ids they have handled.
- **Proof.** Stop Kafka and make a transfer. It works, and the fraud alert arrives after Kafka is back.
- **Code.** [`OutboxRelay`](../backend/src/main/java/com/finedge/common/messaging/OutboxRelay.java), [`FraudListener`](../backend/src/main/java/com/finedge/fraud/messaging/FraudListener.java).
- **Next question.** "Is it exactly once?" Delivery is at least once, the effect is once. See [lesson 3](DAY-3-LESSON.md).

### Story 3: login and permissions

- **Problem.** A JWT is fast to check, but it cannot be cancelled.
- **Solution.** The access token lives for 10 minutes. A refresh token in an HttpOnly cookie gets new ones and works only once. If a used one comes back, somebody has a copy, so that whole login ends.
- **Two different checks.** The permission says "you may read accounts". The ownership check says "this account is yours". Someone else's account answers 404.
- **Code.** [`TokenService`](../backend/src/main/java/com/finedge/auth/service/TokenService.java) and `AuthService.refresh`.
- **Next question.** "How do you log out?" See [lesson 1](DAY-1-LESSON.md).

### Story 4: an AI assistant that a bank could allow

- **Problem.** An LLM invents answers, and customers' data must not leak.
- **Solution.** RAG for rules: the policy texts are cut into pieces, stored as vectors in PostgreSQL, and the best matches go to the LLM with the question. An answer without a source is rejected. For a balance, the LLM only chooses a read-only tool. Java writes that answer, so the number never goes to the AI company.
- **Proof.** A test asks 20 questions with known answers. The same model that Groq runs, in a compressed version on our test machine, got 20 of 20. A small 3B model got 12. That test has not run against Groq itself.
- **Code.** `AssistantService`, `AnswerWriter` and `AccountTools` in [the assistant module](../backend/src/main/java/com/finedge/assistant/service).
- **Next question.** "RAG or fine-tuning?" See [the assistant lesson](ASSISTANT-LESSON.md).

### Story 5: undoing a transfer

- **Problem.** A customer paid the wrong person, or a thief did. Deleting the transfer would destroy the history.
- **Solution.** A new transaction in the opposite direction that points to the first one. It takes only what the receiver still has and never overdraws them.
- **Proof.** `ReversalIT` sends parallel reversals. The money comes back once.
- **Code.** `ReversalService`, explained in [the reversal lesson](REVERSALS-LESSON.md).
- **Next question.** "Is that a rollback?" No. A rollback cancels work that was never committed.

## 4. A demo in 5 minutes

**Prepare it before the call.** Start the bank with Kafka and do the [first tour](RUNNING.md#4-a-first-tour) once, so that you have two customers with accounts, a beneficiary, at least ₹60,000, a bank employee and a fraud analyst. Confirming fraud freezes the customer's account, so let the employee unfreeze it before the next demo. Leave the email address unconfirmed, so that the transfer code shows on the screen. Open the customer in one window and the analyst in a private window. Have two or three screenshots ready in case something fails.

| Minute | Show | Say |
|---|---|---|
| 1 | The customer's dashboard | "This is a simulation with no real money." |
| 2 | Transfer ₹60,000 to a beneficiary, with the one-time code | "The code belongs to this amount and this receiver only." |
| 3 | The analyst's new alert and its reasons. Confirm the fraud, then return the money | "The transfer did not wait for this check. The event came through Kafka." |
| 4 | Ask the assistant "What is the late fee?" and "What is my balance?" | "The first answer has a source. The second never reached the AI company." |
| 5 | `TransferIT` in IntelliJ | "This is how I know that parallel transfers are safe." |

## 5. Questions about you and the project

**Why did you build a bank?** Banking punishes small mistakes, so it made me learn transactions, locking and security properly. A to-do list would not.

**You come from Laravel. What was hard?** Three things. Spring creates a service once and shares it between all requests, so I must not keep request data in a field. `@Transactional` works through a proxy, so a call inside the same class skips it. And Hibernate remembers what it has read, so I must not load a balance before I lock it.

**Tell me about a bug.** The app did not start on my own PC, although all tests passed elsewhere. Java on my Windows reported the time zone as "Asia/Calcutta", an old name that the PostgreSQL image refused. Now the app sets UTC at the start, and "today" for the bank is calculated separately in India time. I learned that "works on my machine" can go wrong in both directions.

**Did you use AI to build it?** Say yes. For example: "Yes, I built it with Claude. I set the scope, made the decisions, ran it and learned each part. Ask me about any of it." Many commits name Claude, so a "no" would be easy to disprove. Then show that you understand it, for example with story 1.

**Why one application and not microservices?** A transfer needs one database transaction. Across services I would need a saga with compensating steps. The modules have clear borders, so one can move out when there is a reason.

**Which module would you move out first?** Notifications. It only listens to events, so the transfer code would not change. It would need its own database for its messages, and the few direct calls it makes, such as looking up a confirmed email address, would become REST calls or events. The ledger would be the last one.

**What happens with 100 times more users?** First I would measure. The backend keeps no session, so I can run several copies. I expect the shared rows to hurt first: every deposit locks the same cash account. I would split that into several accounts. Then come more Kafka partitions and a read replica for history, never for the balance of a transfer.

**What would you do differently?** Start on Spring Boot 4, because free support for 3.5 ended in June 2026. Encrypt the KYC files. Add a rate limit per IP address.

**How do you know that it works?** Fast tests with Mockito for decisions, integration tests with a real PostgreSQL, Kafka and Redis for SQL and locks, and a Postman run for the whole bank. And a reconciliation report compares every balance with its ledger.

**Is it live?** Yes, as a demo: <https://finedge-revanth.duckdns.org>. It is one EC2 server that runs the same Docker Compose files as my computer. Caddy in front of it does HTTPS. It runs day and night. The AI assistant, test payments and login mails work there too. Open the link before the interview and ask the assistant one question, because its free plan has a daily limit. Keep the local demo ready in case the server is down.

## 6. Claims to be careful with

| Do not say | Say this |
|---|---|
| "It runs on a full AWS setup." | "It runs on one EC2 server with an IAM role, Session Manager and a security group. I made a database backup to S3 by hand. A CloudWatch alarm is designed but not finished." Change this when the alarm works, and after you have restored a backup. |
| "It runs on Kubernetes in production." | "The live demo runs on Docker Compose. I also wrote a Helm chart, tested on Kind with a crash, an update and a rollback." |
| "It has payments." | "It has Razorpay's test mode, and I completed a test payment on the live demo. No real money moves." Loan instalments through Razorpay were tested with a stand-in only. |
| "Every kind of mail was tested with Gmail." | "Mails arrive through my Gmail. The automatic tests use a test inbox." Name only the kinds that you saw arrive. |
| "Every customer's address is verified." | "Real mails need a code that reached the inbox. The code on the screen is only for demos and can be switched off by a setting." |
| "SonarQube checks every pull request." | "I scanned it with a local SonarQube. The step on GitHub is ready but not switched on." Change this after you set it up. |
| "The chatbot is always right." | "It shows its source, so the customer can check it." |
| "It is microservices." | "It is a modular monolith." |
| "It has thousands of users." | "It is a portfolio simulation. I have not load tested it." |

## 7. Numbers to remember

| What | Number |
|---|---|
| Modules, not counting shared code | 10 |
| Roles | 5 |
| Database migrations | 22 |
| Automatic tests | 103 fast and 163 integration tests in the backend, 53 for the website |
| Access token, refresh token | 10 minutes, 7 days |
| Limit per transfer, per account and day | ₹1,00,000 and ₹2,00,000 |
| One-time code needed | From ₹25,000, or any amount within 24 hours of adding the beneficiary |
| Fraud alert, high risk | From 50 points, from 80 points |
| Cached summary lives | 60 seconds |
| Kafka tries before the dead-letter topic | 4, and 5 for mails |

## 8. Where to find questions by topic

| Topic in the job advert | Read the questions in |
|---|---|
| Java, Spring Boot, security | [Lesson 1](DAY-1-LESSON.md), [Mails and forgot password](EMAIL-LESSON.md), [One-time codes](OTP-LESSON.md) |
| Transactions, SQL, locking | [Lesson 2](DAY-2-LESSON.md), [Reversals](REVERSALS-LESSON.md), [PDF statement](STATEMENT-LESSON.md) |
| Kafka, Redis | [Lesson 3](DAY-3-LESSON.md) |
| React | [Lesson 4](DAY-4-LESSON.md) |
| Scheduled jobs, payments | [Daily bank job](DAY-END-LESSON.md), [Razorpay](PAYMENTS-LESSON.md) |
| AI, RAG | [Assistant](ASSISTANT-LESSON.md) |
| Testing, code quality | [Mockito](MOCKITO-LESSON.md), [SonarQube](SONARQUBE-LESSON.md) |
| DevOps, cloud | [Docker](DOCKER-LESSON.md), [CI](CI-LESSON.md), [CD](CD-LESSON.md), [Kubernetes](KUBERNETES-LESSON.md), [AWS](AWS-LESSON.md) |

## 9. How to practise

1. Say the 30 seconds aloud until you need no paper.
2. Take one story a day. Open its code, change one line and see which test fails, then undo it. Start with the lock: remove `@Lock(...)` above `lockAll` in `BankAccountRepository` and run `TransferIT`. Four tests fail.
3. Draw the picture from section 2 from memory.
4. Take five questions from one lesson, answer aloud, then read the answer.
5. Do the demo twice from start to end.
