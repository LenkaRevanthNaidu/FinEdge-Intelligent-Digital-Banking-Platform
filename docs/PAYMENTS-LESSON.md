# Payments lesson: "Add money" and loan instalments with Razorpay test mode

Written for someone who knows Laravel. Backend paths are under `backend/src/main/java/com/finedge/`.

## 1. What we built and why

A customer pays in Razorpay's window, and the money appears in their FinEdge account. Razorpay's test mode moves no real money. FinEdge refuses to start with a live key.

The main idea: **the browser may never decide that a payment happened.** Anyone can change JavaScript or send a request by hand. Only Razorpay, proven by a signature or asked directly, can say "paid".

## 2. Get your test keys

1. Sign up at <https://dashboard.razorpay.com>. Razorpay's guide says that test mode is available [as soon as the sign-up is complete](https://razorpay.com/docs/payments/dashboard/test-live-modes). Business verification is for live mode, so skip it.
2. Switch the dashboard to **Test** mode.
3. Open **Account & Settings → Websites & API keys → Generate Key**. [No website is needed](https://razorpay.com/docs/payments/dashboard/account-settings/api-keys) in test mode.
4. Put both values in your `.env`, never in chat or on GitHub:

```
RAZORPAY_KEY_ID=rzp_test_...
RAZORPAY_KEY_SECRET=...
```

5. Restart the backend. Log in again too, because the new permission is stored in the login token.

In the payment window use Razorpay's [test cards](https://razorpay.com/docs/payments/payments/test-card-details) or [test UPI IDs](https://razorpay.com/docs/payments/payments/test-upi-details), never your own card. A test card leads to a practice bank page where you choose *Success* or *Failure*.

Without keys everything else works, and the page says that adding money is not set up.

## 3. Follow one payment

```
AddMoneyPage            amount, "Continue to Razorpay"
  → POST /payments/orders           PaymentService.start: owner? active? limits?
      → Razorpay: create an order   the amount is now fixed on Razorpay's side
      ← our row: PENDING
  → Razorpay's window               card details go to Razorpay, never to FinEdge
  ← payment id + signature
  → POST /payments/orders/{id}/confirm
      1. RazorpaySignature          is the proof real?
      2. RazorpayClient             was the money collected, and how much?
      3. SettlementService.complete      lock the order, write the ledger, set PAID
  ← receipt
```

In the ledger, `INTERNAL-RAZORPAY` is debited and the customer credited. That internal account shows what Razorpay owes the bank.

## 4. Laravel to Spring

| Laravel | Here |
|---|---|
| `config('services.razorpay.key')` | `RazorpayProperties`, checked at startup |
| `Http::withBasicAuth(...)->post(...)` | `RestClient` in `RazorpayClient` |
| `hash_hmac('sha256', $text, $secret)` | `Mac` in `RazorpaySignature` |
| `hash_equals($a, $b)` | `MessageDigest.isEqual(a, b)` |
| `$request->getContent()` for a webhook | `@RequestBody byte[]` |
| CSRF exception for the webhook route | `permitAll()` in `SecurityConfig` |
| `DB::transaction` and `lockForUpdate()` | `@Transactional` and `@Lock(PESSIMISTIC_WRITE)` |
| `Http::fake()` | `FakeRazorpay`, a small real HTTP server |

## 5. The signature

Razorpay and FinEdge both know the key secret. Razorpay signs `order_id|payment_id` with it. We compute the same signature and compare. Without the secret nobody can make a valid one.

We use the order id **from our database**, not the one the browser sent. Otherwise a customer could pay ₹1 and use that proof for a ₹50,000 order. `PaymentIT.forgedOrBorrowedProofAddsNothing` tries exactly that.

## 6. Paid, but the answer got lost

| What goes wrong | What helps |
|---|---|
| The browser closes after paying | **Check payment** on the page asks Razorpay |
| The button is clicked twice, or browser and webhook report together | Row lock, then `PAID` is final |
| A bug tries it twice anyway | Unique constraints on the payment id and on the ledger's idempotency key |
| Razorpay is down | The order stays `PENDING`. Check again later |
| The account is frozen after paying | The order stays `PENDING` until the account is active again |

**Webhooks.** A webhook is Razorpay's server calling ours. It works even if the customer's browser is gone. Razorpay cannot reach `localhost`, so on your PC *Check payment* does that job. The webhook endpoint is built and tested with signed test messages. It starts working when the backend has a public address and `RAZORPAY_WEBHOOK_SECRET` is set. Its address will be `/api/v1/payments/razorpay/webhook`, with the events `payment.captured` and `order.paid`.

## 7. Why two services?

`PaymentService` calls Razorpay and has **no** `@Transactional`. `SettlementService` changes the database and never calls Razorpay. A transaction holds a database connection. If it waited for Razorpay, a slow day there could use up all our connections and stop every transfer.

## 8. Paying a loan instalment

On the loan page, **Pay** now offers two ways: from a FinEdge account, or **Pay with Razorpay**. The second reuses everything above. Only three things differ:

| | Add money | Loan instalment |
|---|---|---|
| Who decides the amount | The customer, within limits | The loan. The browser sends only the loan id and instalment number |
| Ledger | Razorpay account → customer's account | Razorpay account → loan account. The customer's balance does not change |
| Orders | A new one each time | One for each instalment, used again after an unfinished attempt |

**The hard case.** Asha opens Razorpay's window. In another tab she pays the same instalment from her account. Then she also pays in Razorpay's window. The instalment must not be paid twice, but her second payment was really collected. So the money goes to her account, and she is told so. `outcome` on the payment order remembers which it was: `INSTALMENT_PAID` or `ACCOUNT_CREDITED`.

**Who may call whom.** `payment` calls `loan` through the interface `LoanInstalments`, and `loan` does not know that Razorpay exists. Another payment company would change nothing there.

**In the browser.** A modal `<dialog>` lies above everything else on the page, and nothing behind it can be clicked. Razorpay's window would be stuck behind ours, so the loan page closes its dialog first.

## 9. Testing and debugging

- `RazorpayRulesTest`: live keys refused, signature compared with one made by OpenSSL, rupees to paise.
- `PaymentIT`: forged proof, wrong amount, outage, frozen account, someone else's order, eight reports at once.
- `LoanPaymentIT`: both ways at once, a late payment, someone else's loan, instalments out of order.
- "Razorpay did not answer as expected": read the backend log. `401` means wrong keys.
- "Not set up yet": the keys are missing in `.env`, or the backend was not restarted.
- "You do not have permission": log out and in again.

## 10. Interview questions

**Why create the order on the server?**
The amount is then fixed by the backend. If the browser set it, a customer could change ₹5,000 to ₹5.

**You have a valid signature. Why ask Razorpay again?**
The signature proves that the payment belongs to the order. It does not say whether the money was collected or only reserved. The question also gives the exact amount.

**What is the difference between authorized and captured?**
Authorized means the customer's bank reserved the money. Captured means it was collected. We add money only for captured payments, and capture an authorized one first.

**How do you stop one payment from being counted twice?**
The order row is locked, so reports wait for each other, and the second sees `PAID`. Unique constraints in the database are the last guard.

**The webhook endpoint is public. Is that safe?**
It accepts only bodies signed with the webhook secret. The signature covers the exact bytes, so we check it before parsing JSON.

**Why compare signatures with `isEqual` and not `equals`?**
`equals` stops at the first difference. An attacker could measure the time and guess the signature piece by piece.

**Why no Idempotency-Key when creating an order?**
A second order moves no money. Only a payment does, and each payment counts once.

**Are you storing card data?**
No. Cards are typed in Razorpay's window. FinEdge stores only Razorpay's order and payment ids.

**A customer pays one instalment twice in two ways. What happens?**
Both take a lock on the loan row, so one comes first. The second sees that the instalment is paid. From an account, nothing is charged. From Razorpay, the money was already collected, so it is added to the customer's account.

**Why not refund it through Razorpay?**
A refund is a second remote call that can fail and needs its own retries. Crediting the account happens in the same database transaction. A real bank might offer both.
