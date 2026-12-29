# Audit page lesson: who did what, and when

Written for someone who knows Laravel. Backend paths are under `backend/src/main/java/com/finedge/`.

## 1. What we built and why

Since Day 1, every important action writes a row into `audit_logs`: logins, KYC decisions, transfers, frozen accounts, loan decisions. Until now nobody could read them without SQL. The administrator now has a page to search them.

Banks need this for two questions: *what did this employee do?* and *who touched this account?*

## 2. See it work

1. Restart the backend. Migration V17 runs by itself.
2. Log in as the administrator and open **Audit records** in the menu.
3. Choose *Login failed* under **What** and press **Search**.
4. Press a link in the column **About**. You see the whole story of that one record.
5. Open **Users** and press **What they did** beside a person.

## 3. Follow one search

```
AuditPage.jsx        the filters are in the address: /audit?actor=...&action=...
→ AuditController    @PreAuthorize("hasAuthority('AUDIT_READ')")
→ AuditTrailService  email → user id, dates → moments in India time
→ AuditService       common/audit, knows only ids
→ AuditLogRepository one SELECT with only the conditions that were chosen
→ AuditTrailService  adds the emails, one query for the whole page
```

Why two services? `common` may not depend on a module, and only `auth` knows which email belongs to a user id. `ModuleBoundaryTest` fails if we mix them.

## 4. The interesting parts

**A repository that cannot delete.** `JpaRepository` brings `delete` and `deleteAll`. `AuditLogRepository` extends the empty `Repository` interface and lists only what it needs: save and find. Code that tries to delete a record does not compile.

**Filters that may be missing.** `AuditFilter.toSpecification()` adds one condition for each value that is set. The values are bound as parameters, so typing SQL into the search box does nothing.

**A typing mistake is an error.** An unknown email answers 404. An empty list would look like "this person did nothing", which is dangerous on an audit page.

**A day is an Indian day.** 28 December starts at 18:30 UTC on the 27th. `BankCalendar` turns the date into the right moment.

**Saved together.** `AuditService.record` uses `Propagation.MANDATORY`: it joins the transaction of the caller or fails. If the transfer is rolled back, so is its audit record.

## 5. Laravel to Spring

| Laravel | Here |
|---|---|
| `spatie/laravel-activitylog` | `AuditService.record` |
| `->when($action, fn ($q) => $q->where(...))` | `Specification` in `AuditFilter` |
| `Gate::authorize('audit.read')` | `@PreAuthorize("hasAuthority('AUDIT_READ')")` |
| `->with('user')` against N+1 | `users.findAllById(ids)`, once for each page |
| `->paginate(20)` | `PageRequest.of(page, size, sort)` and `PageResponse` |

## 6. Interview questions

**Is hiding the menu entry enough?** No. Anyone can call the API without the website. The test `onlyTheAdministratorMayRead` tries all four other roles and expects 403.

**What is the difference between a log file and an audit record?** A log file helps developers and may be deleted after some weeks. An audit record is business data: who, what, which record, when. It is saved in the same transaction as the change.

**Can someone still change the records?** Not through the application. Someone with the database password can. A real bank would take away UPDATE and DELETE rights from the application's database user and copy the records to storage that can only be written once.

**Why the indexes in V17?** The page always sorts by time. Without an index PostgreSQL would read and sort the whole table to show 20 rows.

**What gets slow with millions of rows?** Counting all matches, and pages far at the end, because `OFFSET` walks over everything before them. The next step is keyset pagination: "20 records older than this one".

**Why sort by time and id?** Two records can have the same time. Without the id their order could change between two pages, and a record could appear twice or never.

## 7. Mistakes to avoid

- Putting passwords, tokens or one-time codes into the details.
- Writing the audit record after the transaction. A crash in between loses it.
- Giving the page an edit or delete button "for cleaning up".
