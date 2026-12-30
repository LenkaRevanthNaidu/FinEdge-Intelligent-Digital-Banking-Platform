# Mockito lesson: testing one class alone

FinEdge has two kinds of tests, and each proves something the other cannot.

| | Unit test with Mockito | Integration test |
|---|---|---|
| Example | `MoneyMovementServiceTest`, `LoanServiceTest` | `TransferIT`, `LoanIT` |
| What runs | One service class. Everything around it is fake | The whole application with a real PostgreSQL |
| Speed | Milliseconds per test, no Docker | Seconds, needs Docker |
| Proves | The decision: is this allowed, and what is called? | The result: SQL, locks, rollback, permissions |
| In Laravel | PHPUnit `TestCase` with Mockery | Feature test with `RefreshDatabase` |

## 1. The words

| Mockito | Meaning | Mockery |
|---|---|---|
| `@Mock` | A fake object. It does nothing until you tell it to | `Mockery::mock(LedgerService::class)` |
| `when(x.find(1)).thenReturn(y)` | Decide what the fake answers | `->shouldReceive('find')->with(1)->andReturn($y)` |
| `when(...).thenThrow(ex)` | Let the fake fail | `->andThrow($ex)` |
| `doThrow(ex).when(x).use(...)` | The same for a `void` method, which `when` cannot wrap | `->andThrow($ex)` |
| `verify(x).post(...)` | This call must have happened once | `->once()`, or `shouldHaveReceived` on a spy |
| `verify(x, never()).post(any())` | This call must not have happened | `->shouldNotHaveReceived('post')` on a spy |
| `any()`, `eq(5)` | Any value, exactly this value. If one argument uses a matcher, all must | `Mockery::any()` |
| `ArgumentCaptor` | Catch the object that was passed, to look inside it | `Mockery::on(fn ($arg) => ...)` or `capture($arg)` |
| `InOrder` | The calls must come in this order | `->ordered()` |

`@ExtendWith(MockitoExtension.class)` creates the fakes before every test. It also fails a test that prepares an answer nobody asks for, so old setup does not pile up.

The services take everything through their **constructor**. That is why a test can hand them fakes with a plain `new`, without starting Spring.

One default to know: a fake returns `null`, `0`, `false`, an empty list or `Optional.empty()` when you prepared nothing.

## 2. The transfer tests

File: `backend/src/test/java/com/finedge/transaction/service/MoneyMovementServiceTest.java`

| Test | What it proves | Tool |
|---|---|---|
| `postsTheTransferAndAnnouncesIt` | The right accounts and amount reach the ledger, and the event names the right people | `ArgumentCaptor` |
| `locksBothAccountsBeforeCheckingAndPosting` | Lock first, then check, then move | `InOrder` |
| `aRepeatedRequestGetsTheFirstReceiptAndMovesNothing` | A double click does not pay twice | `never()`, `verifyNoInteractions` |
| `refusesAReceiverWhoIsNotABeneficiary` | No saved beneficiary, no transfer | `Optional.empty()` |
| `allowsATransferThatUsesTheDailyLimitExactly` | Exactly Rs 200,000 a day is allowed | `when` |
| `refusesOnePaisaMoreThanTheDailyLimit` | One paisa more is not | `when`, `never()` |
| `asksForACodeBeforeARiskyTransfer` | A large transfer without a code stops | `when` |
| `aWrongCodeMovesNothing` | A wrong code stops before the ledger | `doThrow` |

Look at the two limit tests. Most mistakes sit at the edge, such as `>=` where `>` was meant. With a fake we simply say "Rs 199,500 was sent today". With a real database we would first have to make those transfers.

## 3. The loan tests

File: `backend/src/test/java/com/finedge/loan/service/LoanServiceTest.java`

| Test | What it proves | Tool |
|---|---|---|
| `withoutKycNothingIsEvenLookedUp` | KYC comes first | `verifyNoInteractions` |
| `olderLoansCountWhenCheckingTheIncome` | Old and new instalments together may use half the income | `when` |
| `instalmentsMayUseTheAllowedIncomeExactly` | The exact edge is allowed | `verify` |
| `theDatabaseStopsASecondApplicationThatPassedTheFirstCheck` | The database's unique rule becomes a clear message, not a crash | `thenThrow` |
| `approvingPaysTheLoanOutAndAnnouncesIt` | The right amount goes to the right account | `verify` |
| `approvingTwicePaysOutOnce` | The second approval is refused | `times(1)` |
| `aFailedPayOutIsNotAnnounced` | No event and no audit record if the money did not move | `thenThrow` |
| `payingAPaidInstalmentAgainCollectsNothing` | An instalment is collected once | `never()` |

The fourth test shows where Mockito is strongest. Two requests must pass the first check at the same moment, which is hard to arrange with a real database. The fake just throws the database's error.

`LoanApplication` is real in these tests, not a mock. Fake the neighbours, but use real objects for plain data and rules.

## 4. What mocks cannot prove

- `InOrder` shows that `lock` is called first. Only `TransferIT` shows that PostgreSQL then really makes the second transfer wait.
- `@Transactional` does nothing here, because Spring is not running. Only the integration tests prove rollback.
- A mock answers what you told it, even if the real class would not.

That is why FinEdge keeps both kinds.

## 5. Run them

In PowerShell, inside `finedge\backend`. Docker is not needed:

```
.\mvnw.cmd test "-Dtest=MoneyMovementServiceTest,LoanServiceTest"
```

**Try this:** in `MoneyMovementService.checkLimits`, change the last `> 0` to `>= 0` and run them again. `allowsATransferThatUsesTheDailyLimitExactly` fails. Change it back. A test that never fails proves nothing.

## 6. Interview questions

**What is Mockito for?** It replaces the objects around a class with fakes, so I can test that class's decisions quickly and alone.

**What is the difference between `when` and `verify`?** `when` prepares an answer before the call. `verify` checks after it that a call happened.

**What is the difference between a mock and a spy?** A mock is completely fake. A spy wraps a real object, and real methods run unless I replace them.

**What is the difference between `@Mock` and `@MockitoBean`?** `@Mock` is plain Mockito without Spring. `@MockitoBean` puts the fake into a Spring test's application context. It replaced `@MockBean`, which Spring Boot 3.4 deprecated.

**What is `@InjectMocks`?** It creates the class under test and passes the mocks in. I call the constructor myself, because then a missing argument is a compile error.

**When do you not use mocks?** For SQL, locks and transactions. There I use a real PostgreSQL in Docker through Testcontainers.

**How did you test that a transfer is not paid twice?** Twice over. A Mockito test shows that a repeated key returns the first receipt and posts nothing to the ledger. An integration test sends copies of one request in parallel to a real database and checks that the money moved once.
