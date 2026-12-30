# One-time code lesson: a check before risky transfers

Written for someone who knows Laravel. Backend paths are under `backend/src/main/java/com/finedge/`.

## 1. What we built and why

The fraud module looks at a transfer **after** the money moved. A one-time code (OTP) is a check **before** it moves. If somebody steals a password, they still need the customer's phone.

**Later addition:** a customer who confirmed the email address gets the code [by mail](EMAIL-LESSON.md). What follows is for everybody else, also for an address that was confirmed [only for a demo](EMAIL-LESSON.md#5-a-demo-with-a-dummy-address).

There is no real SMS here. The page shows the message in a box called *Simulated SMS*. That is only for a simulation, because a code on the same screen protects nobody.

## 2. The rules we chose

| Question | Rule |
|---|---|
| When is a code needed? | ₹25,000 or more, or any amount in the first 24 hours after adding the beneficiary |
| Between your own accounts? | Never, because the money stays with you |
| How long does it work? | 5 minutes, for one transfer |
| Wrong code? | 3 tries, then ask for a new code |
| How many codes? | 5 per account in 15 minutes |

All of them are in `application.yml` under `finedge.transactions.otp`. `OTP_SHOW_CODE=false` hides the code. Risky transfers are then impossible until a real SMS service is connected in `TransferOtpService.send`.

## 3. See it work

1. Restart the backend. Migration V16 runs by itself. Nobody has to log in again.
2. As a customer, add a new beneficiary and send ₹10. The page asks for the code.
3. Type a wrong code first. Then type the right one.
4. Send ₹10 to one of your own accounts. No code is asked.

## 4. Follow one transfer

```
POST /transfers                → 422 OTP_REQUIRED, nothing moved
POST /transfers/otp            → 201, "SMS" with the code
POST /transfers + "otp"        → 201, money moved
```

All three requests carry the **same `Idempotency-Key`**, because they are one intended transfer. The class `MoneyMovementService` does this:

```
1. lock both accounts
2. same key already paid?  answer again, move nothing
3. beneficiary, limits, frozen, balance
4. risky?  no code: OTP_REQUIRED.  code: TransferOtpService.use
5. LedgerService.post
```

Step 3 comes before step 4, so nobody types a code for a transfer that cannot work.

## 5. Why it is safe

| Danger | What stops it |
|---|---|
| The website skips the code step | The backend decides. The page only shows what the backend asks for |
| A code for ₹10 to Ravi is used for ₹99 to a thief | The row stores both accounts and the amount, and they must match |
| Someone tries all codes | 3 tries per code and 5 codes per 15 minutes: 15 guesses out of 1,000,000 |
| Eight guesses at the same moment | They wait for the row lock on the account, so the tries are counted one by one |
| The database is stolen | Only a BCrypt hash of the code is stored |
| Used twice | `used_at` is saved in the same database transaction as the money |

**The most interesting line** is `@Transactional(noRollbackFor = WrongOtpException.class)`. Normally an exception undoes everything. Then the failed try would be undone too, and an attacker could guess for ever. This one exception keeps the counter, and at that point no money has moved yet. The login uses the same idea for wrong passwords.

## 6. Laravel to Spring

| Laravel | Here |
|---|---|
| `random_int(0, 999999)` | `SecureRandom.nextInt(1_000_000)`, never `Random` |
| `Hash::make($code)`, `Hash::check(...)` | `PasswordEncoder.encode`, `matches` |
| `DB::transaction` rolls back on every exception | Same, unless `noRollbackFor` names the exception |
| `config('bank.otp.valid_for')` | `TransactionProperties.Otp`, checked when the app starts |
| `RateLimiter::tooManyAttempts` | Counting rows of the last 15 minutes under the account lock |
| `Notification::send($user, new OtpSms)` | The comment in `TransferOtpService.send`, where an SMS service would go |

## 7. Interview questions

**Why not check the code in React?** Anyone can call the API without the website. A rule that protects money must live in the backend.

**Why tie the code to the amount and the receiver?** Otherwise a virus could change the transfer after the customer got the code. European payment rules call this *dynamic linking*. The SMS also names the amount and the account, so the customer can notice a change.

**What if the answer to the last request is lost?** The customer presses again with the same key and code. The key is found first, so the first receipt comes back and nothing moves twice.

**Why BCrypt and not SHA-256?** There are only a million codes. With a fast hash, a thief with the database could try all of them at once. BCrypt slows that down, and the 5 minutes do the rest.

**Is SMS a good second factor?** Better than none, but SIM cards can be taken over and people can be tricked into reading the code aloud. Approval in the bank's app or a passkey is stronger.

**Why does the fraud module still exist?** The code asks "is it really you?". The fraud rules ask "is this normal?". A customer who was tricked types the right code.

## 8. Mistakes to avoid

- Putting the code in the API answer of a real bank. Here a setting does it, and only for the simulation.
- Making a new `Idempotency-Key` for the request with the code. It would be a different transfer.
- Limiting the tries per code but not the number of codes.
