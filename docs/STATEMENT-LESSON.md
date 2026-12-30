# Statement lesson: a PDF the customer can download

Written for someone who knows Laravel. Backend paths are under `backend/src/main/java/com/finedge/transaction/`.

## 1. What we built and why

On the page **Transactions**, a customer presses **Download statement**, picks two dates and gets a PDF. It shows the name, the account, the period, four totals and every transaction, oldest first. Each page repeats the column titles and says "Page 1 of 3".

Customers need this for a visa, a loan or taxes. For us it is a good example of three things: a report that must add up, a file as an answer, and a download behind a login.

## 2. Try it

1. Start the bank and log in as a customer who has some transactions.
2. **Transactions**, then **Download statement**, then **Download PDF**.
3. Now choose a From date two years ago. The bank answers *A statement covers at most one year*.

In Postman it is the request *Asha's statement as PDF*. The address is `GET /api/v1/accounts/{id}/statement?from=2026-12-01&to=2026-12-30`.

## 3. Follow one download

```
StatementDialog.jsx           two dates and a button
  → saveFile.js               asks with the access token, then hands the file to the browser
TransactionController         only a customer may call this
  → AccountStatementService   WHAT: owner, period, opening balance, lines, totals
  → StatementPdf              HOW: fonts, colours, table, page numbers. Returns bytes
```

**What** and **how** are separate classes. The rules can be tested without a PDF, and the design can change without touching a rule. `StatementPdf` shows numbers and never calculates one.

## 4. The four totals

```
opening balance + money in − money out = closing balance
```

- **Opening balance:** every ledger entry already stores the balance after it. So the newest entry before the first day has the answer, and nothing has to be summed from the beginning.
- **Closing balance:** the balance after the last line, not the balance of today.
- **The check:** the service calculates the left side and compares it with the right side. If they differ, the customer gets an error and no PDF. A missing statement is a problem, but a wrong one is worse.

## 5. Five decisions worth explaining

| Problem | Solution |
|---|---|
| The service asks the database several times. A transfer could arrive between two questions and be in one number but not in the other | `isolation = REPEATABLE_READ`: all queries of this transaction see the same moment |
| "30 December" starts at a different moment in India than in UTC. The server runs in UTC | Both dates become moments in the bank's time zone. A payment at 11:59 PM belongs to that day |
| One request for ten years could fill the server's memory | At most one year and 5,000 transactions |
| A customer changes the account id in the address | The service looks only among the caller's own accounts. Another id gives 404, the same as an id that does not exist |
| A normal link cannot send the access token, so it would get 401 | JavaScript loads the file with the token and gives it to the browser as a temporary `blob:` address |

The PDF is made for each request and never saved. So no file with a customer's data lies on the server, and nothing has to be deleted later.

## 6. The library

**OpenPDF** is free, under the LGPL or the MPL. Using it unchanged in a public project is fine. It continues iText 4, the last iText before its licence became the AGPL, which asks you to publish your whole application or pay. We use version 3 because version 4 needs Java 25.

The PDF uses Helvetica, a font every PDF reader brings along, so the file is only a few kilobytes. The price: Helvetica has no ₹ sign, so the statement says **INR**, and it has no Hindi letters, so those become `?`.

## 7. Laravel to Spring

| Laravel | Here |
|---|---|
| `Pdf::loadView('statement', $data)` (dompdf) | `StatementPdf` builds the table with Java code instead of a Blade view |
| `return $pdf->download('name.pdf')` | `ResponseEntity<byte[]>` with the header `Content-Disposition: attachment` |
| `$user->accounts()->findOrFail($id)` | `accounts.of(userId)` filtered by id, else 404 |
| `$request->validate(['from' => 'date'])` | `@RequestParam @DateTimeFormat LocalDate from` |
| `->with('transaction')` | `@EntityGraph(attributePaths = "transaction")` |
| `->limit(5001)` | `Limit.of(MAX_LINES + 1)`. The one extra line tells us that there are too many |

## 8. Interview questions

**How do you make sure that a statement is right?** Three layers. The database refuses entries that do not balance and refuses to change old ones. All queries of a statement see one moment. And the statement checks its own sum before it goes out.

**Why REPEATABLE READ here and not everywhere?** PostgreSQL's normal level, READ COMMITTED, lets each query see what is newest. For most requests that is fine. A report compares results of several queries, so they must fit together. For transfers we use row locks instead, because there we also write.

**Would you do this in the request for a million rows?** No. I would put a job in a queue, write the file piece by piece to storage such as S3, and send the customer a link that expires. One year of one customer is small, and here it took about a tenth of a second.

**Why `attachment`?** It tells the browser to save the file. `inline` would open it in a tab. The type `application/pdf` says what it is.

**How do you test a PDF?** The test makes a real file, reads its text back and looks for the names and numbers. How it looks has to be checked by opening one.

**What would a real bank add?** A password on the file, a digital signature so that nobody can change a number unnoticed, letters for every Indian language, and an audit record for each download.

## 9. What was tested

- Automatic tests with a real PostgreSQL: the totals, a deposit one second before the period starts, another customer (404), an employee (403) and three wrong periods.
- Automatic tests of the file: names, amounts, several pages, letters that the font does not have, and an empty period.
- Automatic tests with fakes: too many transactions, a statement that does not add up, and the website's dialog.
- The running application in the same Java image that Docker uses, with 51 transactions on 3 pages, downloaded through the website in Chromium.
- **Not tested:** other browsers, a real phone, and a statement near the limit of 5,000 transactions.
