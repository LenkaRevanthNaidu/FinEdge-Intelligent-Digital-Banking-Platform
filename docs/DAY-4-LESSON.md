# Day 4 lesson, part 1: the React website

Written for someone who knows Laravel. Paths are under `frontend/src/`. The AI assistant gets its own part.

## 1. What we built and why

Every feature of Days 1 to 3 now has a page. One website serves five roles, and each role sees only its own menu.

The new idea is that **the page is not made on the server**. Laravel sends finished HTML from Blade. Here the server sends one empty HTML file and some JavaScript. That JavaScript draws the pages and asks the backend for JSON.

## 2. Laravel to React

| Laravel | Here | Difference to remember |
|---|---|---|
| Blade view | Component, a function that returns JSX | Runs in the browser and again whenever its data changes |
| `@include('card', [...])` | `<Card title="...">` | The values passed in are called props |
| `@foreach` | `items.map(...)` with a `key` | The key tells React which row is which |
| `routes/web.php` | `routes.jsx` | Changing pages does not reload the browser |
| Controller loads data for the view | `useApi('/accounts')` in the page | The page exists before the data does, so it needs a loading state |
| `@error('phone')` | `error.fields.phone` | Same idea, from the JSON `errors` list |
| Session cookie | Access token in memory and refresh cookie | See section 5 |
| Vite in Laravel | Vite | The same tool |

## 3. Three React ideas you need

**State.** `const [amount, setAmount] = useState('')` is a value the component remembers. Calling `setAmount` draws the component again. You never change the page by hand.

**Effects.** `useEffect` connects a component to something outside React: a request, a timer, a browser event. The function it returns cleans up. `useApi` uses it to cancel a request when you leave the page.

**Hooks of our own.** A function that starts with `use` can bundle state and effects. Every page here is built from three: `useApi` loads, `useAction` sends, `useForm` holds the inputs.

## 4. Follow one transfer

```
TransferPage          fill in, check the amount's format
  → dialog            show exactly what will be sent
  → useAction.run     block a second click
  → client.post       add the token and the Idempotency-Key
  → Vite proxy        /api goes to port 8080
  → TransactionController → MoneyMovementService → LedgerService → PostgreSQL
  ← receipt           or a JSON error with a code and a message
```

**When the answer gets lost.** The transfer may have worked, and the customer cannot know. `lib/idempotency.js` keeps the same key while the details stay the same, so pressing *Send money* again gives the first receipt and moves no money twice.

**Money.** `0.1 + 0.2` is `0.30000000000000004` in JavaScript. So the backend sends money as text, `money()` formats that text, and the website never adds amounts. The EMI also comes from the backend. A `Number` is used only for the length of a bar, the height of a line and the officer's rough income percentage.

## 5. Login and tokens

| Token | Lives | Kept in | Why there |
|---|---|---|---|
| Access | 10 minutes | A JavaScript variable | An injected script finds nothing in `localStorage` |
| Refresh | 7 days | `HttpOnly` cookie | JavaScript cannot read it at all |

1. A request answers 401 because the access token ran out.
2. `client.js` calls `/auth/refresh`. The browser adds the cookie by itself.
3. The first request is sent again with the new token. The user notices nothing.

**The trap.** A refresh token works once. If two requests refresh at the same time, the backend sees the second as theft and ends the session. So requests share one refresh, and tabs take turns with `navigator.locks`.

**After a login** every role lands on its dashboard at `/`. Reloading a page keeps you where you are.

**Hiding a page is not security.** `routes.jsx` leaves out pages of other roles to keep the menu clear. Anyone can change JavaScript in their own browser. The real check is `@PreAuthorize` and the ownership check in the service.

## 6. Testing and debugging

- `npm test`: 19 tests with Vitest, which works like JUnit. The most important ones are in `api/client.test.js`: one shared refresh, and the same idempotency key on a repeat.
- `npm run lint` finds unused code and wrong use of hooks.
- In the browser press F12. **Network** shows each request with its JSON. **Console** shows errors.
- Page empty or error note? Look at the request in **Network** first. 401 is login, 403 is the role, 404 can also mean "not yours", 422 is a business rule.
- Each request appears twice in development. `StrictMode` runs effects twice on purpose to uncover missing clean-up. The built website does it once.

Try it: open **Network**, choose *Offline*, send a transfer, go online and press *Send money* again.

## 7. Interview questions

**Why keep the access token in memory and not in localStorage?**
Any script on the page can read `localStorage`. A variable inside a module is much harder to reach, and the token lives only 10 minutes. The cost is one refresh after a page reload.

**Does that make XSS harmless?**
No. An injected script can still send requests as the user while the page is open. React escapes text by default, and this project never inserts raw HTML.

**Is the refresh cookie open to CSRF?**
It is `SameSite=Strict` and sent only to `/api/v1/auth`. All other endpoints need the `Authorization` header, which another website cannot add.

**Why is there no CORS setup?**
The browser sees one address, because the development server passes `/api` on to Spring Boot. On Day 5 nginx can do the same.

**Why no Redux?**
Almost all data belongs to the server and to one page. The only shared state is the user and the short messages, and React context is enough for those.

**Why fetch and not Axios?**
The one thing we needed from Axios is an interceptor for the 401. That is a few lines in `client.js`, and one dependency less.

**How do you stop a double transfer?**
The button is blocked while a request runs, and the backend accepts each idempotency key once. The first is for comfort. Only the second is a guarantee.

**What is the `key` in a list for?**
React uses it to match old and new rows. We also use it on purpose: `<History key={account.id}>` starts fresh when the account changes, so no old filter stays.
