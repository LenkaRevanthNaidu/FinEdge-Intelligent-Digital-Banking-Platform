# Reversal lesson: undoing a wrong or stolen transfer

Written for someone who knows Laravel. Backend paths are under `backend/src/main/java/com/finedge/`.

## 1. What we built and why

Before this, confirming fraud froze the account, but the money stayed with the receiver. Now it can go back. A bank never deletes or edits a transfer. It adds a **new transaction in the opposite direction** that points to the old one.

| | Asha (sender) | Ravi (receiver) |
|---|---|---|
| Transfer of ₹100 | DEBIT 100 | CREDIT 100 |
| Reversal | CREDIT 100 | DEBIT 100 |

Both stay in the history for ever. Asha sees that she paid and that she got it back.

## 2. The rules we chose

| Question | Rule |
|---|---|
| Who returns stolen money? | The fraud analyst who confirmed the alert, and only after confirming it |
| Who returns a wrong transfer? | The bank employee assigned to the **sender**, with a reason, and only if the receiver agreed |
| The receiver spent some of it? | We take what is left. The rest can be returned later with another reversal |
| The receiver spent everything? | Refused with `NOTHING_TO_RETURN` |
| Can a balance go below zero? | Never. The bank does not pay the difference either |
| Is an account frozen? | Fraud: the money moves anyway. Wrong transfer: refused |

Why must the receiver agree? The money is legally in their account, and the sender made the mistake. Confirmed fraud is different. These are simple rules for a simulation, not legal advice.

Customers and administrators cannot reverse anything. If a customer could, they could pay a shop and take the money back.

## 3. See it work

1. Restart the backend. Log in **again** as the bank employee, because the new permission is stored in the login token.
2. **Wrong transfer:** open a customer, press *Transactions*, then *Reverse* beside a sent transfer.
3. **Fraud:** send ₹50,000 or more to a new beneficiary (Kafka must run). As the fraud analyst, start the investigation, confirm the fraud, then press *Return money to the sender*.
4. Look at both customers' transactions and notifications, and at the administrator's report. The books still add up to zero.

## 4. Follow one reversal

```
POST /transfers/{id}/reversals          POST /fraud/alerts/{id}/return-money
  → ReversalService.reverseWrongTransfer   → FraudInvestigationService.returnMoney
                                              → TransferReversals.reverseFraud
          both → ReversalService.reverse
              1. lock both accounts
              2. add up what was returned before
              3. same Idempotency-Key? answer again, move nothing
              4. amount = the smaller of "still missing" and "receiver's balance"
              5. LedgerService.post: REVERSAL, receiver → sender
              6. audit record and TransferReversed event, in the same transaction
```

The fraud module never touches the ledger. It only calls the interface `TransferReversals`.

## 5. Why it is safe

| Danger | What stops it |
|---|---|
| Two people press the button together | Both wait for the same row locks. The second then sees that nothing is missing |
| A lost answer and a retry | The same `Idempotency-Key` gets the first answer |
| Somebody edits the old transfer | The database trigger from migration V7 refuses every UPDATE and DELETE |
| A reversal that points nowhere | `ck_transactions_reversal`: type REVERSAL and the link exist together or not at all |
| Reversing a reversal or a deposit | Only a `TRANSFER` is found, everything else is a 404 |

**The order matters.** If we added up the returned money *before* the lock, two requests could both read "nothing returned yet" and pay twice. This mistake is called *check-then-act*.

The amount returned so far is not stored on the transfer. It is the sum of its reversals, so it can never disagree with the ledger.

## 6. Laravel to Spring

| Laravel | Here |
|---|---|
| `Account::whereIn(...)->lockForUpdate()` | `AccountPostings.lock` |
| `$transfer->reversals()->sum('amount')` | `LedgerEntryRepository.sumReturned` |
| `$this->authorize('reverse', $transfer)` | `@PreAuthorize` for the permission, then the service checks the assigned customer |
| `'receiver_agreed' => 'accepted'` | `@AssertTrue boolean receiverAgreed` |
| Fraud service calls the ledger model directly | Not possible: `ModuleBoundaryTest` allows only the `api` package |

## 7. Interview questions

**How do you undo a wrong transfer?** With a new transaction in the opposite direction that references the first one. The ledger is append-only, so auditors see the mistake and the correction.

**Why not `DELETE` or `UPDATE`?** The history would be lost, every later `balance_after` would be wrong, and nobody could prove what happened.

**What if the receiver already spent the money?** We recover what is left and never overdraw the account. The rest stays visible as missing and can be recovered later. A real bank would also follow the money and might place a lien, which blocks an amount in an account.

**How do you stop a double reversal?** Row locks on both accounts, and the sum of earlier reversals is read after the lock. A test sends six requests at once and expects one success.

**Why may a fraud reversal ignore a freeze?** A freeze stops the customer from moving money. Here the bank is acting, and confirmed fraud always leaves the sender's account frozen, so the refund would otherwise be impossible.

**Is a reversal the same as a database rollback?** No. A rollback cancels work that was never committed. A reversal corrects work that was committed, possibly weeks ago. In microservices this idea is called a *compensating transaction*, and the Saga pattern is built on it.

## 8. Mistakes to avoid

- Changing the old transfer's status to "reversed" as the only record. The money must move in the ledger too.
- Letting the website send the amount. The backend calculates it after the lock.
- Counting a reversal as a transfer. It would use up the daily limit and could raise a fraud alert.
