# Daily bank job lesson: interest, overdue loans and late fees

Written for someone who knows Laravel. Backend paths are under `backend/src/main/java/com/finedge/`.

## 1. What we built and why

A bank does work that nobody asks for by clicking. Every night it "closes the day". Banks call this *end of day* (EOD). Closing one day in FinEdge does this, in this order:

1. **Interest earned:** every savings account earns one day of interest on its balance at the end of that day.
2. **Interest paid:** only on the last day of a month, everything earned so far goes to the customer.
3. **Instalments:** each instalment that is due is collected from the account that received the loan.
4. **Overdue and late fee:** an instalment that could not be collected becomes overdue. If it is still unpaid at the end of the third day after the due date, a late fee is added.

The values are in `application.yml`. They are examples, not the rates of a real bank.

| Setting | Value |
|---|---|
| Savings interest | 3% a year, calculated daily, paid monthly |
| Days without a fee | 3 after the due date |
| Late fee | 2% of the instalment, once for each instalment |

## 2. See it work

1. Restart the backend and log in **again** as administrator. The new permission is stored in the login token.
2. Open **Day end**. The bank closes finished days by itself, about ten seconds after the start and then every 15 minutes.
3. Under *Try it without waiting*, choose the due date of a loan instalment and close the days.
4. Log in as the customer. Look at the transactions, the loan's schedule and the notifications.

To see a late fee, first move the money out of the account, then close three days more than the due date.

The bank's date only moves forward. After closing days ahead, new loans count from the bank's date.

## 3. Follow one day

```
DayEndScheduler or the admin page
  → DayEndService.closeAll          one day after the other, no gaps
      → close(day)                  waits for its turn, then checks "already closed?"
          → SavingsInterestService.accrue    one transaction for all accounts
          → SavingsInterestService.pay       month end: one transaction per account
          → LoanCollections.collect          one transaction per loan
          → save the row in bank_days        last, so an interrupted day is done again
```

## 4. How interest is calculated

Interest for one day = closing balance × 3 ÷ 100 ÷ 365.

₹1,00,000 earns ₹8.219178 a day. We store six decimals in `interest_accruals` and round once, when it is paid. Rounding to paise every day would give a balance of ₹50 nothing, because ₹0.0041 becomes ₹0.00.

*Accrued* means earned but not paid yet. Each row also keeps the balance and the rate, so the bank can explain every rupee later.

In the ledger, `INTERNAL-INTEREST` is debited and the customer credited. A late fee debits the customer and credits `INTERNAL-FEES`. The books still add up to zero.

## 5. Why it is safe to run twice

A job can crash halfway, or two servers can start it together. Running a job again without a different result is called *idempotent*.

| Danger | What stops it |
|---|---|
| Two runs at the same time | `pg_advisory_xact_lock`: the second waits, then sees the finished day |
| Interest for a day twice | Unique constraint on account and date |
| Instalment collected twice | The loan is locked, a paid instalment is skipped, and the ledger key `loan:{id}:{number}` is unique |
| Late fee twice | The fee is stored on the instalment, and one that has a fee gets no second one |
| Computer off at midnight | The job asks "which days are not closed?" and catches up |
| One broken loan | Its own transaction fails and is counted under *Failures*. The others continue |

## 6. A bug we avoided

If the balance is too low, `debit` throws an exception. In Spring, an exception that leaves a `@Transactional` method marks the **whole** transaction for rollback, even if the caller catches it. The overdue mark would be lost too. So `collectIfPossible` locks the account, asks `canDebit`, and returns an empty `Optional` instead.

## 7. Laravel to Spring

| Laravel | Here |
|---|---|
| `Schedule::call(...)->everyFifteenMinutes()` | `@Scheduled` in `DayEndScheduler` |
| One cron line that runs `schedule:run` | Nothing: the scheduler runs inside the application |
| `->withoutOverlapping()`, `->onOneServer()` | The advisory lock in `BankDayRepository.waitForTurn` |
| `DB::transaction` inside a loop | `Propagation.REQUIRES_NEW` |
| `Carbon::setTestNow()` | `BankCalendar`, but as a real feature |
| `config('bank.late_fee')` | `LoanProperties.LateFee`, checked at startup |

## 8. Interview questions

**How do you calculate savings interest?** Daily on the closing balance, stored with six decimals, paid monthly and rounded once.

**Why not run it with a simple cron at midnight?** If the server is off at midnight, that day is lost. We store which days are closed and work through the missing ones.

**What if the job crashes halfway?** Finished steps are already saved. The day has no row in `bank_days`, so it runs again, and constraints stop anything from happening twice.

**Why not one big transaction for the whole day?** It would lock every account until the end, and one error would undo everybody's work.

**Why is there no interest on the late fee?** The fee is charged once on the instalment and never on another fee, so a debt cannot grow by itself. India's central bank has [the same rule for penal charges on loans](https://www.business-standard.com/amp/finance/news/no-further-interest-on-penal-charges-rbi-issues-new-guidelines-for-loans-123081800156_1.html).

**A customer opened Razorpay before the fee was added and paid the old amount. What happens?** The money does not cover the instalment any more, so it goes to the customer's account. The next daily run collects from there.

**What would you change for millions of accounts?** Read accounts in pages, split them between workers (Spring Batch does this), and keep the same constraints.

## 9. Mistakes to avoid

- Calculating with today's balance when the job is late. We read the balance at the end of *that* day from the ledger.
- Using `double` for interest.
- Letting the job skip the ledger with a direct `UPDATE` of the balance.
- Sending "close 5 days" from the website. A repeated request would close 10. We send the last day instead.
