# Docker lesson: the whole bank with one command

Written for someone who knows Laravel. All numbers were measured on 29 Dec 2026 on a Linux computer in the cloud.

## 1. What we built and why

Until now Docker ran only PostgreSQL, Kafka and Redis. You started Spring Boot in IntelliJ and React with npm. Now one command starts everything (Mailpit, the test inbox for [mails](EMAIL-LESSON.md), came later):

```bash
docker compose --profile app up -d --build --wait
```

Someone who wants to try your project needs only Docker (and Node.js once, to create `.env`). No Java, no Maven, no "works on my machine". The same two images are the base for Kubernetes and AWS later.

## 2. Five words you need

| Word | Meaning | Compare with |
|---|---|---|
| **Image** | A read-only package: the app and everything it needs | A class |
| **Container** | One running copy of an image | An object made from the class |
| **Dockerfile** | The recipe for an image | A deploy script |
| **Volume** | Storage that stays when the container is deleted | Laravel's `storage/` kept outside the release folder |
| **Compose** | A file that describes several containers together | Laravel Sail uses exactly this |

## 3. See it work

1. Stop the backend in IntelliJ and the website in the terminal, because the ports are the same.
2. Run the command above. The first time downloads a lot and takes minutes.
3. Open <http://localhost:5173>. Your old users and accounts are there, because the database volume is the same.
4. `docker compose ps` shows five containers with *healthy*.
5. `docker compose logs -f backend` shows the log. `docker stats` shows the memory.
6. `docker compose --profile app down` stops everything. The data stays. **Never add `-v`**, because that deletes the database.

## 4. Follow one request

```
Browser      http://localhost:5173/api/v1/accounts
→ frontend   nginx: starts with /api/, so pass it on
→ backend    Spring Boot at http://backend:8080, found by its service name
→ postgres   at postgres:5432, also by name
```

Every other address gets a file. `/transfers` is no file, so nginx sends `index.html` and React Router shows the page. That is `try_files`, the same line you know from Laravel's nginx setup, where it ends in `index.php`.

## 5. The interesting parts

**Two stages** (`backend/Dockerfile`, `frontend/Dockerfile`). The first stage has Maven or Node.js and builds. The second takes only the result. Maven, npm and the source code are not in the final image. That makes it smaller and gives an attacker less to use.

**Layers.** Every `COPY` is a layer, and Docker reuses layers that did not change. Our jar has about 219 MB of libraries and 2 MB of our own code. We split it, so a change in one class replaces only the 2 MB layer. A rebuild took 10 seconds. In the frontend, `package.json` is copied before the code for the same reason.

**localhost is a trap.** Inside a container, `localhost` is that container, not your computer. So Compose gives the backend `DB_HOST=postgres`. Kafka needs two addresses, because it *tells* its clients where to connect: `localhost:9092` for IntelliJ and `kafka:29092` for containers.

**Secrets stay out.** Compose hands `.env` to the container when it starts (`env_file`). It is never copied into an image. The build sees only the folders `backend` and `frontend`, and `.env` lies above both. Anyone who gets an image can read every file in it.

**Not root.** Both containers run as a normal user.

**Healthy, not only started.** Java needs 10 seconds before it can answer. The health check asks `/actuator/health/readiness`, and the website waits for it (`depends_on` with `service_healthy`).

**Memory.** The backend may use 640 MB. Java takes 35% of that for its heap, where your objects live. The rest is for classes, threads and the AI model, which sit outside the heap. A Java heap of 100% would get the container killed.

**Profiles.** `docker compose up -d --wait` still starts only the helpers, for work in IntelliJ. The profile `app` adds the other two.

## 6. Memory on a small PC

| Container | Used after a full Postman run |
|---|---|
| backend | about 500 MB |
| kafka | about 205 MB |
| postgres | about 50 MB |
| frontend | about 5 MB |
| redis | about 5 MB |
| mailpit | about 11 MB |

Docker Desktop itself needs memory too. On a PC with 8 GB, close IntelliJ first. To save 200 MB, leave Kafka, Redis and Mailpit out:

```bash
docker compose up -d --build --wait backend frontend
```

Notifications, mails and fraud alerts then wait in the database. To bring them back, run `docker compose up -d --wait kafka redis mailpit` and then `docker compose restart backend`. The restart is needed, because the backend looks up Kafka's address only when it starts. The waiting events can take up to a minute.

## 7. Laravel to Docker

| Laravel | Here |
|---|---|
| Laravel Sail | `docker-compose.yml` |
| nginx + PHP-FPM | nginx + Spring Boot with its own Tomcat |
| `composer install --no-dev` | second stage without Maven |
| `npm run build` into `public/build` | first stage of `frontend/Dockerfile` |
| `php artisan migrate` on deploy | Flyway, when the backend starts |
| `.env` on the server | `env_file` in Compose |

## 8. Interview questions

**What is the difference between an image and a container?** An image is the read-only package. A container is a running process made from it, with its own thin writable layer. One image can run many containers.

**Is a container a virtual machine?** No. A virtual machine has its own operating system kernel. Containers share the host's kernel, so they start faster and need less memory.

**Why a multi-stage build?** The tools for building do not belong in production. The result is smaller and has fewer weak points.

**How do you make Docker builds fast?** Put what rarely changes first. We copy the libraries before our own classes, and `package.json` before the source.

**How do containers find each other?** Compose creates a network with its own name server. The service name is the host name.

**What happens to data when a container is deleted?** It is gone, unless it is in a volume. Ours are `postgres-data`, `kafka-data` and the folder `storage/kyc`.

**How do you handle secrets?** Never in the image or in Git. We pass them at start. In Kubernetes they come from a Secret, on AWS from Secrets Manager.

**Why not Alpine for the backend?** Alpine uses musl instead of glibc. The native library of our embedding model is built for glibc. The website has no such library, so it does use Alpine.

**What does Java need to know about containers?** Its memory limit. Java 21 reads the container's limit, and `MaxRAMPercentage` sets the heap's share. If heap and native memory together pass the limit, Linux kills the process with exit code 137.

**Why nginx and not `npm run dev`?** The dev server is for writing code. nginx only sends finished files, uses 5 MB and passes `/api` on.

## 9. Mistakes to avoid

- `docker compose down -v` deletes the database.
- Changed code but no change on the screen? You forgot `--build`.
- Changed `.env`? Run the `up` command again. `restart` does not read the file again.
- Ollama on your own computer is not at `localhost` for the container. Use `AI_BASE_URL=http://host.docker.internal:11434`.
- Do not run the backend in IntelliJ and in Docker at the same time. Both want port 8080.
