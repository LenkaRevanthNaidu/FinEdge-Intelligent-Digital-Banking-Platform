# SonarQube lesson: a second pair of eyes on the code

SonarQube reads the code without running it and lists what looks wrong. It knows thousands of typical mistakes. In Laravel terms: PHPStan or Larastan, plus Pint's style rules, plus a coverage report, with a website that remembers every result.

## 1. Which SonarQube, and what does it cost?

| | SonarQube Cloud | SonarQube Community Build |
|---|---|---|
| Where it runs | On Sonar's servers | On your own computer, in Docker |
| Cost | Free for public repositories, with up to 5 members | Free |
| Memory on your PC | None | About 2.7 GB in our test |
| Pull requests | Checks each one into `main` | Only one branch |

FinEdge uses the **Cloud**, because the repository is public and an 8 GB PC has no room for the server. The free plan does not allow your own quality gate. Its standard one is fine for us. Source: [Sonar's plans](https://docs.sonarsource.com/sonarqube-cloud/administering-sonarcloud/managing-subscription/subscription-plans), read in December 2026.

## 2. Turn it on (about 10 minutes, once)

Do this after the pull request is merged. Until you do this, the *Code quality* check stays green and only says that it was skipped. Button names may differ a little.

1. Open <https://sonarcloud.io> and sign in **with GitHub**. Choose the EU region if it asks.
2. Install its GitHub app for your account and allow only the FinEdge repository. Choose the **Free** plan. If a page wants a card, stop: that is the wrong plan.
3. Press **+**, then **Analyze new project**, and choose FinEdge. For *new code* choose **Previous version**.
4. Open the project's *Administration → Analysis Method* and turn **Automatic Analysis off**. It cannot measure test coverage, and our own scan fails while it is on.
5. Open the project's *Information* page. Compare the **organization key** and **project key** with the first lines of [`sonar-project.properties`](../sonar-project.properties). They are my guess of the names SonarQube will choose, so correct the file if they differ.
6. Press your picture, then *My Account → Security*, and generate a token.
7. On GitHub open the repository's *Settings → Secrets and variables → Actions → New repository secret*. Name: `SONAR_TOKEN`. Value: the token. **Never put it in the code, in `.env` or in a chat.**
8. On GitHub open *Actions → CI → Run workflow*. The result appears on sonarcloud.io.

## 3. The words

| Word | Meaning |
|---|---|
| Static analysis | Checking code by reading it. Tests are *dynamic*, they run it |
| Bug | Code that probably does the wrong thing |
| Vulnerability | Code that an attacker might use |
| Code smell | Code that works but is hard to maintain |
| Technical debt | The estimated time to repair all code smells |
| Coverage | The share of the code that the tests ran |
| Quality gate | The pass mark. One failed condition and the check is red |
| New code | What changed since a chosen moment. The gate looks only at this |

**Why only new code?** An old project may have thousands of issues, and nobody repairs them in one week. But everybody can keep *today's* change clean. Sonar calls this *Clean as You Code*. The standard gate wants no new issues, at least 80% coverage and at most 3% copied lines in new code.

## 4. How it works here

```text
Backend tests    → JaCoCo notes which Java lines ran        → jacoco.xml ┐
Website checks   → Vitest notes which JavaScript lines ran  → lcov.info  ┤
                                                                         ↓
Code quality job → scanner reads code + classes + both files → SonarQube Cloud → gate: green or red
```

- **`sonar-project.properties`** says where the code, tests and reports are. One project covers Java, React, Docker, Kubernetes and the workflow.
- **JaCoCo** is a Java agent: it sits inside the JVM during the tests and marks each line that runs. In PHP, Xdebug or PCOV does this for `php artisan test --coverage`.
- **SonarQube does not run the tests.** It only reads the reports, so the scan reuses what the two test jobs made.
- **Compiled classes.** Java rules need the types, not only the text, so the job also gets `target/classes` and the libraries.
- **`fetch-depth: 0`** downloads the whole Git history. Without it SonarQube cannot tell which lines are new.
- **The token** is visible to one step only. Pull requests from forks do not get it, so a stranger cannot steal it.
- **`sonar.qualitygate.wait=true`** makes the job wait and turn red if the gate fails.
- **It warns, it does not block.** *Publish images* does not wait for this job, so a problem at Sonar cannot stop a release. A strict team would add `quality` to `needs`.

## 5. What the first scan found

I ran it on 30 December 2026 on a Community Build server. 13,000 lines, 29 issues, 76.2% coverage, 0% copied code. The Java modules have between 85% and 98% coverage. The website has 48%, so that is where more tests would help most.

**Repaired:**

- **A crash in the code that hides personal data** (`PersonalData.java`, 2 issues). Two regular expressions used one stack frame per repetition. A text of about 5,000 characters ended in a `StackOverflowError`. Customers could not reach it, because a question has at most 500 characters, but the next caller might not have that limit. The repair is one extra `+`, which tells Java never to step back. A new test uses 200,000 characters.
- **Sorting text without saying how** (`AuditPage.jsx`).
- **No memory limit on the Kubernetes test pod** (3 issues).

**Looked at and left as they are.** A tool sees a pattern, not the reason. After step 2 you can open each one, choose **Accept** or **False positive** and write the reason. That is the normal way of working:

| What it says | Why it is fine |
|---|---|
| CSRF protection is off | The API uses an `Authorization` header, which a browser never sends by itself. The refresh cookie is `SameSite=Strict` |
| MD5 is weak | True for passwords. Here it only notices whether the policy documents changed |
| Uploads over 8 MB | Two KYC documents of 5 MB each, on purpose |
| `index.html` has no title | React sets one for each page. A second one would win over it |
| Promise not awaited (6) | Four are React Router's `navigate`, where nothing follows. The other two handle their errors inside `open` |
| Records with a byte array (2) | `equals` would compare the array's address, but nobody compares these records |
| `autoFocus` on the code field, `tabIndex` on the chat | The first saves a click. The second lets keyboard users scroll the chat |
| No disk limits in Kubernetes (9) | A fair point. A real cluster should set them after measuring. Memory limits are there |

## 6. Try it yourself

- Coverage of the website, no SonarQube needed: `npm run test:coverage` in `frontend`, then open `coverage/lcov-report/index.html`.
- Coverage of the backend: `.\mvnw.cmd verify` in `backend`, then open `target/site/jacoco/index.html`.
- In IntelliJ, the free plugin **SonarQube for IDE** underlines the same problems while you type.
- A local server, only on a computer with memory to spare. `docker run -d --name sonar -p 9000:9000 sonarqube:community`, open <http://localhost:9000> (admin / admin, then a new password) and make a token under *My Account → Security*. Run both coverage commands and `.\mvnw.cmd dependency:copy-dependencies`, then in the project folder:

```powershell
$env:SONAR_HOST_URL = "http://localhost:9000"
$env:SONAR_TOKEN = "your local token"
npx @sonar/scan@5.1.0
```

## 7. Tested and not tested

- **Tested:** the same scanner, version and settings file as in the workflow, against a real Community Build server. Clean code passed the gate. A file with a planted mistake and no tests failed it with exit code 1.
- **Not tested:** the scan against SonarQube Cloud, because that needs your account. Its rules are not exactly the same, so the numbers may differ a little.

## 8. Interview questions

**What does SonarQube do that tests do not?** Tests show that the cases you thought of work. Static analysis finds known bad patterns in all the code, also in lines no test runs. You need both.

**What is a quality gate?** A set of conditions that new code must meet. In CI it turns the pull request red.

**Is 100% coverage a good goal?** No. Coverage shows which lines ran, not whether the test checked the result. I want high coverage where mistakes cost money, such as transfers and the ledger, and less for simple screens.

**How does SonarQube know the coverage?** It does not measure it. JaCoCo and Vitest write reports during the tests, and the scanner sends them along.

**How do you handle a false positive?** Read the rule first, because it is often right. If it really does not apply, mark it with a reason so that the next person knows. Do not switch the rule off for the whole project.

**Tell me about something it found.** A regular expression that overflowed the stack with long input. It was hidden behind a length limit. I made the quantifier possessive and added a test with 200,000 characters.

**Where does the token live?** In GitHub's encrypted secrets. Only the scan step can read it, and pull requests from forks never get it.
