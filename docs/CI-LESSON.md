# CI lesson: GitHub runs the tests for you

Written for someone who knows Laravel. The file is `.github/workflows/ci.yml`.

## 1. What we built and why

Until now the tests ran only when you remembered to run them. Now GitHub runs them on every pull request and again after every merge into `main`. You see a green tick or a red cross before you merge.

This is **CI, continuous integration**: every change is checked automatically, in small steps. **CD, continuous delivery or deployment**, would also put the checked version on a server. This lesson is about CI. The [CD lesson](CD-LESSON.md) continues where it ends.

## 2. Five words you need

| Word | Meaning | Compare with |
|---|---|---|
| **Workflow** | One YAML file that says when to run and what to do | A deploy script in Forge or Envoyer |
| **Event** | What starts it: a pull request, a push, a button | An event in Laravel, and the workflow is its listener |
| **Job** | A group of steps on one computer. Jobs run at the same time | A queued job on its own worker |
| **Step** | One command or one action, in order. If one fails, the job stops | One line of the script |
| **Runner** | A new, empty Linux computer from GitHub, deleted afterwards | A fresh server for every run |

An **action** (`uses: actions/checkout@v6`) is a ready-made step, like a Composer package. `@v6` is its version.

## 3. The three jobs

| Job | What it runs | What it catches |
|---|---|---|
| Backend tests | `./mvnw verify` | Broken bank rules, SQL, security, Kafka events |
| Website checks | `npm ci`, lint, tests, build | Broken pages, unused code, a build that fails |
| Docker images | Builds both images, starts all five containers, calls the website and the API. Then installs the same images in a small Kubernetes cluster ([lesson](KUBERNETES-LESSON.md)) | An image that builds but does not start, a broken Helm chart |

They are the same commands you run on your PC. A check that exists only on GitHub is hard to repair.

Later two more jobs were added: *Publish images* ([CD lesson](CD-LESSON.md)) and *Code quality* ([SonarQube lesson](SONARQUBE-LESSON.md)).

## 4. Follow one run

```
You push to a branch with a pull request
→ GitHub reads .github/workflows/ci.yml and starts three empty computers
→ each one downloads the code (checkout), then Java or Node
→ backend: Testcontainers starts PostgreSQL, Kafka and Redis in Docker, the tests run, Docker removes them
→ every command ends with an exit code: 0 is good, anything else fails the job
→ the pull request shows three results
```

## 5. The interesting parts

- **`npm ci`, not `npm install`.** It installs exactly what `package-lock.json` says. `composer install` with a `composer.lock` does the same.
- **`cache: maven`.** The runner starts empty, so libraries would download every time. The cache keeps them until `pom.xml` changes. GitHub includes 10 GB.
- **`permissions: contents: read`.** Each run gets a token for your repository. Ours can only read, so a bad library cannot push code with it.
- **`concurrency`.** Push twice quickly and the first run stops, because its result no longer matters.
- **No secrets.** The tests use a fake Razorpay and a fake LLM. For Docker, `init-env.mjs` makes random passwords that disappear with the runner. If a workflow needs a real key, it goes into GitHub's *Secrets*, never into the file.
- **401 is a success here.** The Docker job calls `/api/v1/accounts` without a login. The answer 401 proves that nginx reached Spring Boot and that security is on.
- **`timeout-minutes`.** A test that hangs is stopped. Without this, GitHub waits up to six hours.

## 6. When a check is red

1. On the pull request, click **Details** next to the red check. The failing step is open.
2. Search the log for `ERROR` or `FAIL`. The first error matters, later ones often follow from it.
3. Run the same command on your PC, repair it, push. The checks start again by themselves.
4. Never delete or skip a test to get a green tick.

A red check only warns you. To make it block the merge, open the repository's *Settings → Branches*, add a rule for `main` and require the three checks.

## 7. What it costs

Nothing. Standard runners are free for public repositories. If you make the repository private, the free plan has a monthly limit of minutes.

## 8. Laravel to GitHub Actions

| Laravel project | FinEdge |
|---|---|
| `php artisan test` | `./mvnw verify` |
| Pint or PHPStan | ESLint |
| `composer install` | Maven reads `pom.xml`, `npm ci` for the website |
| MySQL as a `services:` container in the workflow | Testcontainers starts it from Java, so it works the same on your PC |
| `cp .env.example .env` and `key:generate` | `node scripts/init-env.mjs` |

## 9. Interview questions

**What is the difference between CI and CD?** CI builds and tests every change. Continuous delivery keeps a tested version ready to release with one click. Continuous deployment releases it without a click.

**What does your pipeline do?** Three parallel jobs on every pull request: backend tests with real PostgreSQL, Kafka and Redis through Testcontainers, website lint, tests and build, and a Docker job that starts the full stack and checks its health.

**Why run again on `main` after the pull request was green?** Two pull requests can each be fine alone and break together. The run on `main` tests the real result.

**Why Testcontainers and not H2?** H2 is a different database. It has no pgvector and other locking, so tests could pass and production fail.

**How do you keep secrets safe in CI?** Encrypted GitHub Secrets, the smallest token permissions, and no secrets for pull requests from forks. FinEdge's tests need none.

**How would you add deployment?** The publish job already pushes tested images to a registry. A fifth job with `needs: [publish]` would tell the server to run the new version. For AWS it would log in with short-lived OIDC tokens instead of stored keys.
