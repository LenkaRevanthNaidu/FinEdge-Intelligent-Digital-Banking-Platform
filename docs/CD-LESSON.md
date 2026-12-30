# CD lesson: every merge publishes tested images

Written for someone who knows Laravel. Read the [CI lesson](CI-LESSON.md) first. The code is the job `publish` in `.github/workflows/ci.yml`.

## 1. What we built and why

CI answers "is this change good?". Until now the answer was all you got: the runner was deleted, and the Docker images it had tested went with it.

Now, after a merge into `main`, GitHub keeps those two images in its own registry. Any computer with Docker can run exactly that version, without Java, Maven or Node.js.

| Name | What happens after the tests | FinEdge |
|---|---|---|
| **Continuous integration** | Nothing, you only know it works | Yes |
| **Continuous delivery** | A finished version is stored, ready to release. A person decides when | Yes, this lesson |
| **Continuous deployment** | It goes to the live server by itself | No, there is no server yet |

## 2. Four words you need

| Word | Meaning | Compare with |
|---|---|---|
| **Registry** | A store for Docker images. Ours is GHCR, the GitHub Container Registry, at `ghcr.io` | Packagist, but for whole apps |
| **Tag** | A name for one version of an image | A Git tag or a Composer version |
| **Artifact** | A file one job leaves for another job | A build zip that Envoyer copies to the server |
| **Push / pull** | Upload / download an image | `git push` / `git pull` |

## 3. Follow one merge

```
You press Merge
→ three jobs test the backend, the website and the images, at the same time
→ the Docker job packs the two images it has just tested into one file
→ all three green? The publish job starts. One red? It is skipped and nothing is published
→ it loads that file, logs in to ghcr.io and pushes both images
→ the images wait there. Nothing is running anywhere yet
```

On a pull request the publish job shows *skipped*. That is right, because the change is not accepted yet.

## 4. The interesting parts

- **`needs: [backend, frontend, docker]`.** Jobs normally run together. `needs` makes this one wait, and it runs only if all three passed. This line is the safety gate.
- **Build once.** We do not build again for publishing. A second build could download a newer base image, and then you would publish something nobody tested.
- **Two tags.** `sha-34fc511` is the Git commit, so you always know which code is inside. We never reuse it for other code. `latest` moves to the newest version with every merge. People use `latest` to try the app. Servers should use the `sha-` tag, so they never change by surprise.
- **The race.** Merge twice quickly and the older run may finish last. It would put `latest` back to old code. So the job first asks GitHub for the newest commit on `main`, and moves `latest` only if that is its own.
- **`packages: write` only here.** The jobs that run the tests and thousands of libraries can only read. Only the small publish job may write to the registry.
- **No stored password.** `github.token` is made for each run and stops working afterwards. There is no key to leak.
- **No secrets in the image.** `.env` is never copied in. Each computer gives its own when the container starts, the same idea as Laravel's `.env` staying outside Git.

## 5. Use the published images

The registry may start each package as private. If a download says `denied` or `unauthorized`, open your GitHub profile, then *Packages*, the package, *Package settings*, *Change visibility*, *Public*. Do this for both. GitHub does not let you make a public package private again. The code is public already, and the images contain nothing more.

Stop the backend in IntelliJ and the website first, because the ports are the same. Then, in the project folder:

```bash
docker compose -f docker-compose.yml -f docker-compose.published.yml --profile app up -d --wait
```

The second file changes only what it names: take the two images from GitHub, do not build. Your data stays, because the database volume is the same.

**Go back to an older version** (rollback). In PowerShell:

```powershell
$env:FINEDGE_VERSION = "sha-1234567"     # a tag from the package's page on GitHub
docker compose -f docker-compose.yml -f docker-compose.published.yml --profile app up -d --wait
Remove-Item Env:FINEDGE_VERSION          # the next start uses the newest again
```

A rollback changes the program, not the database. Flyway does not undo migrations, so an old version may not fit a newer database. That is why teams add columns first and delete old ones a few releases later.

## 6. What it costs

Nothing. The runners are free for public repositories, public packages are free, and GitHub currently charges nothing for container images at all. It promises at least a month's notice before that changes.

## 7. Laravel to CD

| Laravel project | FinEdge |
|---|---|
| Forge deploys when you push to `main` | The publish job runs when you merge into `main` |
| Envoyer's `releases/20261230` folders | `sha-` tags |
| The `current` link that points to the newest release | The tag `latest` |
| `composer install` on the server | Not needed, the libraries are inside the image |
| Envoyer rollback | Start an older `sha-` tag |

## 8. Interview questions

**Describe your CI/CD pipeline.** Every pull request runs backend, website and Docker checks in parallel. After a merge the same checks run on `main`, and only if all pass, the tested images are pushed to GitHub's registry, tagged with the commit. A server or Kubernetes can then pull that exact version.

**Continuous delivery or deployment?** Delivery. A tested version is always ready, but a person starts the release. Deployment would add one job that updates the server.

**Why not deploy `latest`?** It points to something else tomorrow. Two servers can run different code under the same name, and you cannot say what to go back to. A commit tag is exact.

**Why pass the image between jobs and not rebuild it?** Build once, promote everywhere. What you tested, byte for byte, is what you ship.

**How does the pipeline log in to the registry?** With the token GitHub creates for each run, limited to writing packages, in one job. No long-lived password is stored.

**How do you roll back?** Start the previous commit tag. It takes as long as a pull. Database changes must stay compatible with the version before.

**What is still missing?** A server to deploy to, a scan of the images for known security holes, and signed images.
