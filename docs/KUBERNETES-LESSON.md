# Kubernetes lesson: a cluster that repairs itself, with Helm

Written for someone who knows Laravel. Read the [Docker lesson](DOCKER-LESSON.md) first. The code is in `deploy/helm/finedge`.

## 1. What we built and why

Docker Compose starts our five containers on one computer. If that computer stops, the bank is gone, and an update means a short break.

**Kubernetes** runs containers on a group of computers, a **cluster**. You do not say "start this". You say "I want two backends", and Kubernetes keeps comparing that wish with reality and repairs the difference, day and night. This is called **desired state**.

**Laravel comparison:** Supervisor has `numprocs=2` and restarts a queue worker that dies. Kubernetes does that for every part of the app, and on many servers.

**Helm** is the package manager. Our chart is one folder of templates, and one command installs, updates or rolls back everything in it.

## 2. The words you need

| Word | Meaning | In FinEdge | Compare with |
|---|---|---|---|
| **Pod** | The smallest unit, usually one container | One running backend | One worker process |
| **Deployment** | Keeps a number of equal pods running and replaces them in updates | backend, frontend, redis | A Supervisor program |
| **StatefulSet** | The same for programs with data: fixed name, own disk | postgres, kafka | A database server you do not swap |
| **Service** | A fixed name and address in front of pods that come and go | `finedge-backend:8080` | An nginx `upstream` |
| **ConfigMap** | Settings that are not secret | Addresses of the other programs | `config/*.php` |
| **Secret** | Passwords and keys | `finedge-env`, made from `.env` | `.env` |
| **PersistentVolumeClaim** | "Please give me a disk" | The database, KYC documents | A mounted `storage/` folder |
| **Probe** | A question Kubernetes keeps asking a pod | `/actuator/health/...` | A health check in Forge |
| **Chart / release** | The Helm package / one installation of it | `finedge` / `finedge` | A Composer package / the installed copy |
| **Kind** | "Kubernetes in Docker", a practice cluster in one container | Only for testing | Laravel Sail |

## 3. Follow one install

```
helm upgrade --install finedge deploy/helm/finedge
→ Helm puts values.yaml into the templates and gets plain Kubernetes YAML
→ it sends that YAML to the cluster's API and is finished
→ Kubernetes creates disks and starts all pods at the same time
→ the backend pod waits in a small first container until PostgreSQL answers
→ the backend starts and Flyway creates the tables
→ its readiness probe says yes, so the Service sends it requests
```

A request then goes: browser → frontend Service → nginx pod → backend Service → one of the backend pods → postgres Service.

See the YAML without installing anything: `helm template finedge deploy/helm/finedge`.

## 4. The interesting parts

- **Three probes, three questions.** *Startup*: has it started? *Readiness*: can it serve now? If not, it gets no requests. *Liveness*: is it stuck? Then it is restarted. Liveness must not check the database. If PostgreSQL were down, Kubernetes would restart every backend again and again, and that repairs nothing.
- **Updates without a break.** `maxUnavailable: 0` starts the new pod first and stops the old one only when the new one is ready. `preStop` keeps the old pod serving 5 more seconds, until everybody knows it is leaving.
- **Requests and limits.** A request is a reservation: Kubernetes looks for a computer with that much free. A limit is the wall. Above the memory limit the container is stopped (`OOMKilled`) and started again.
- **Secrets stay out of the chart.** You make the Secret from `.env` once, and the chart only knows its name. Attention: a Secret is only Base64 text, not encrypted. Its protection is who may read it in the cluster.
- **A strange trap.** For every Service, Kubernetes adds old-style variables to pods, for example `REDIS_PORT=tcp://10.96.0.7:6379`. Our `application.yml` reads `REDIS_PORT` as a number and would fail. `enableServiceLinks: false` switches this off.
- **More than one backend works**, because the app keeps nothing in its own memory: login tokens are signed, data is in PostgreSQL, and the outbox and the daily job use database locks, so two backends never do the same work twice.
- **Fewer rights.** Every container runs as a normal user and cannot gain more rights.
- **Change settings through Helm only.** If you use `kubectl scale`, the next Helm command can stop with a *conflict*, because two owners now claim the same number. This happened in our test. `--force-conflicts` gives it back to Helm.

## 5. Try it

This is optional. Kubernetes itself needs memory beside the bank: together about 1.5 GB in our test, plus Docker Desktop and Windows. On a PC with 8 GB, close IntelliJ and stop the Compose containers first. You need Docker Desktop (it brings `kubectl`), [Kind](https://kind.sigs.k8s.io/docs/user/quick-start/#installation) and [Helm](https://helm.sh/docs/intro/install/).

```bash
docker compose --profile app stop                                   # frees memory and ports, keeps the data
kind create cluster --name finedge --wait 120s
kubectl create secret generic finedge-env --from-env-file=.env      # the same .env as Compose
```

Then **one** of these two:

```bash
# A. The published images. Both packages on GitHub must be public
helm upgrade --install finedge deploy/helm/finedge --wait --timeout 10m

# B. Images built on this computer
docker compose --profile app build
kind load docker-image finedge-backend finedge-frontend --name finedge
helm upgrade --install finedge deploy/helm/finedge -f deploy/helm/local-images.yaml --wait --timeout 10m
```

With B, add `-f deploy/helm/local-images.yaml` to every later `helm upgrade` too.

```bash
helm test finedge --logs                                            # is everything connected?
kubectl port-forward service/finedge-frontend 5173:8080             # leave it open, then http://localhost:5173
```

The cluster has its own new database, so your Compose data is not in it.

**Things to do and watch** (`kubectl get pods --watch` in a second terminal):

| Do | See |
|---|---|
| `kubectl delete pod finedge-postgres-0` | A new pod with the same name, and the data is still there |
| `helm upgrade finedge deploy/helm/finedge --set backend.replicas=2` | A second backend |
| the same with `--set imageTag=sha-0000000` | The new pods cannot start, the old ones keep working |
| `helm history finedge`, then `helm rollback finedge` | Back to the version before |
| `kubectl logs deploy/finedge-backend` | Spring Boot's log |
| `kubectl describe pod <name>` | Why a pod does not start, at the bottom under *Events* |

Remove everything, also the data in the cluster: `kind delete cluster --name finedge`. Your Compose data stays.

## 6. A new version of the bank

1. A merge publishes images with a new `sha-` tag ([CD lesson](CD-LESSON.md)).
2. Write that tag into `appVersion` in `Chart.yaml` and raise `version`.
3. Run `helm upgrade`. It replaces the pods one after the other.

Step 2 is by hand on purpose: Git then shows which version should run. `helm rollback` brings the program back, not the database, because Flyway does not undo migrations.

After changing the Secret, run `kubectl rollout restart deployment/finedge-backend`, because pods read it only when they start. `DB_PASSWORD` is different: PostgreSQL stores it on its first start and does not notice a new one.

## 7. What was tested, and what was not

On 30 December 2026, on Kind with Kubernetes 1.34 and Helm 4, in a cloud workspace:

| Test | Result |
|---|---|
| The Postman collection through nginx, with one backend and with two | 113 of 114 checks passed both times. The last one needs `AI_API_KEY` |
| Java killed | Kubernetes started it again. The website answered 502 for about 15 seconds, because there was one backend |
| PostgreSQL pod deleted | New pod, the same ledger entries and total |
| Two backends restarted while requests kept coming | 511 requests, none failed |
| Update to a version that does not exist, then rollback | The old pods kept serving, no request failed |
| Without Kafka and Redis | The bank starts and answers |
| `helm uninstall`, then install again | Ledger and KYC documents were still there |

GitHub also installs the chart on a fresh Kind cluster for every pull request.

**Not tested:** Docker Desktop on Windows, installing the published images (they were still private), a cluster with several computers, and Groq and Razorpay from inside the cluster.

**Missing for a real bank:** a public address with HTTPS (Ingress or the Gateway API), a managed database with copies and backups, at least three Kafka servers, rules for which pod may talk to which, automatic scaling, monitoring, and encrypted secrets.

## 8. Laravel to Kubernetes

| Laravel project | FinEdge on Kubernetes |
|---|---|
| Supervisor restarts a worker | A Deployment replaces a pod |
| `numprocs=2` | `backend.replicas: 2` |
| `.env` on the server | A Secret |
| `php artisan down` during a deploy | Not needed, a rolling update |
| Envoyer rollback | `helm rollback finedge` |
| `php artisan queue:restart` after a deploy | A changed pod template replaces the pods |

## 9. Interview questions

**Docker or Kubernetes?** Not a choice between two. Docker builds and runs containers. Kubernetes decides where they run, restarts them, connects them and updates them on many machines.

**What happens when a pod crashes?** If its container stops, it is restarted in the same pod, with a growing pause if it keeps crashing (`CrashLoopBackOff`). If the pod itself is gone, the Deployment creates a new one. The Service sends requests only to ready pods.

**Deployment or StatefulSet?** A Deployment's pods are equal and can be swapped, like our stateless backend. A StatefulSet gives each pod a fixed name and its own disk, which PostgreSQL and Kafka need.

**Readiness or liveness?** Readiness decides about traffic, liveness about a restart. A database problem belongs to neither a restart nor liveness.

**Why a Service, if pods have IP addresses?** A pod gets a new address every time it is replaced. The Service keeps one name and shares the requests between the ready pods.

**How do you update without downtime?** A rolling update with `maxUnavailable: 0`, a readiness probe, a short `preStop` pause and graceful shutdown. Database changes must work with the old and the new code, because both run for a moment.

**Is a Secret safe?** It is only encoded. You need access rules, encryption at rest, and often an outside store such as AWS Secrets Manager.

**What does Helm add to plain YAML?** Values instead of copied files, one command for all objects, a history, and rollback.

**Can you set PostgreSQL to three replicas?** Not like this. You would get three separate, empty databases. Copies need replication, so a real bank uses a managed database such as RDS, or an operator.

**Was Kubernetes necessary here?** Honestly, no. One server with Compose is enough for this size. It is here to show the skills, and it pays off with several services, teams and servers.
