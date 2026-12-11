# Every file explained (for complete beginners)

Never touched Docker, Kubernetes or deployment? Start here. Part 1 explains the ideas in plain words. Part 2 goes
through **every file and folder** in the project: what it is, why we need it, where it is used, and what would
break without it. Nothing in this project is there "just because".

> Interactive version with step-by-step deployment: `docs/bookkaro-deploy-handbook.html` (open it in a browser).

## The whole project in one picture

```
YOUR MAC                         GITHUB                                  THE SERVER (Oracle, free)
docker-compose.yml  ──git push──► ci.yml: test, build images ─► GHCR      Argo CD reads deploy/argocd/ + deploy/kubernetes/
runs everything                  writes new version into deploy/kubernetes/  ◄─ reads ─  runs the same images on k3s
(.env = your settings)                                                    (OpenBao = the passwords)
```

Two ways to run the same app:

| | On your Mac | On the server |
|---|---|---|
| Runs on | **Docker Compose** (`docker-compose.yml`) | **Kubernetes / k3s** (`deploy/kubernetes/`) |
| Images | built on your Mac | built by CI, downloaded from GHCR |
| Settings and secrets | `.env` | ConfigMap + OpenBao |
| Started by | `docker compose up -d --build` | Argo CD, from Git (`deploy/argocd/`) |

## Part 1 - the ideas, from zero

| Word | What it is | Think of it as |
|---|---|---|
| **Server** | A computer that is always on and connected to the internet, so other people can use what runs on it. Ours is a free Oracle Cloud computer. | A shop that never closes, versus your Mac which is your kitchen at home. |
| **Port** | A numbered door on a computer. Each program listens behind its own door: our app on 3000, Grafana on 3001, the web on 80 (http) and 443 (https). | Flat numbers in one building: same address, different doors. |
| **Service** | One small program with one job. BookKaro has six: identity (log in), catalog (movies, cinemas, shows), booking (seats), payment, notification, assistant (AI). | Counters in a cinema: tickets, snacks, help desk. Each does one thing well. |
| **Database (Postgres)** | Where data is kept safely: users, shows, bookings. Each service has its own database, so services can't break each other's data. | Each counter keeps its own notebook. |
| **Kafka** | A message line between services. A service posts "BookingConfirmed"; whoever cares (payment, notification) reads it when ready. Nobody waits for anybody. | A notice board: post a note, others read it later. |
| **Redis** | Very fast short-term memory, used as a cache so popular pages (movie lists) don't hit the database every time. | A sticky note with the answer you get asked most. |
| **Gateway (Spring Cloud Gateway)** | The single front door of the app. It checks the login token, reads the address (/api/v1/bookings) and sends the request to the right service. | A receptionist who directs every visitor to the right room. |
| **Docker image** | A sealed package with a program and everything it needs (Java, libraries, settings). Built from a recipe file called a Dockerfile. | A frozen ready-meal: same taste in any kitchen. |
| **Container** | A running image. It is isolated: it cannot see your files or other containers unless we allow it. | The ready-meal heated and served. |
| **Dockerfile** | The recipe that builds an image: start from Java, copy the code, compile, say how to start it. | The recipe card. |
| **Docker Compose** | Starts many containers together on ONE computer, with one file (docker-compose.yml) and one command. We use it on your Mac. | A box of ready-meals for a dinner party, heated together. |
| **Volume** | A folder that survives when a container is deleted, so the database keeps its data. | The fridge: food stays when the cook goes home. |
| **Environment variable / .env** | A setting given to a program from outside (a password, an API key, a URL), instead of writing it in the code. .env is a file of such settings on your Mac; it is never uploaded. | The note on the fridge: "WiFi password: …". |
| **Git / GitHub** | Git saves versions (commits) of the code. GitHub is the shared online copy, plus robots that run on every change. | Save points in a game, and a shared cloud save. |
| **CI (GitHub Actions)** | Robots on GitHub that test and build the code on every push, so broken code never reaches the live site. | Food inspectors checking every dish. |
| **Registry (GHCR)** | GitHub's warehouse for images. CI puts images there; the server downloads them from there. | A warehouse of labelled lunch boxes. |
| **Kubernetes (k8s)** | Runs containers on servers and LOOKS AFTER them: restarts what crashes, replaces old versions one by one, sends traffic only to healthy copies. We run it only on the server. | A restaurant manager who keeps every station staffed. |
| **k3s** | A small, official Kubernetes for one machine, perfect for our single free server. | A manager for a small restaurant. |
| **Pod** | One running copy of a service inside Kubernetes (usually one container). | One waiter on duty. |
| **Deployment** | "Always keep N pods of this service running, from this image." Kubernetes makes it so. | "We always need 2 waiters on the floor." |
| **Kubernetes Service** | A fixed name (booking-service) that always points to the healthy pods. This is how services find each other: service discovery. | A phone contact: you call the name, not the changing number. |
| **Probe (health check)** | Kubernetes asks each pod "started? ready? still alive?" and acts on the answer. | The manager checking on each waiter. |
| **ConfigMap / Secret** | Settings for pods: ConfigMap for normal settings, Secret for passwords. | The notice board vs the locked drawer. |
| **Ingress (Traefik)** | The door from the internet into Kubernetes, for a web address like bookkaro-talha.duckdns.org. Traefik is the program behind that door in k3s. | The building's main entrance. |
| **Kustomize (base, overlay, component)** | A way to write Kubernetes files once (base) and add only what differs for one place (overlay) or one optional feature (component). | A basic recipe, plus your own changes on a sticky note. |
| **Helm chart** | A ready-made package of Kubernetes files for a well-known tool (OpenBao, cert-manager), with settings you can change. | Flat-pack furniture with instructions. |
| **GitOps / Argo CD** | Git is the single truth of what runs. Argo CD on the server reads Git every 2 minutes and makes the server match it. | A manager who checks the official menu and fixes the kitchen to match. |
| **OpenBao + External Secrets** | OpenBao (a free Vault) is a safe for passwords on the server. External Secrets is the trusted helper that copies only what the app needs into Kubernetes Secrets. | A bank locker and the bank employee who fetches from it. |
| **DNS / DuckDNS** | DNS turns a name into an IP address. DuckDNS gives us a free name that points to our server. | The internet's phone book. |
| **HTTPS / certificate (cert-manager, Let's Encrypt)** | The padlock: an encrypted connection. Let's Encrypt gives free certificates; cert-manager gets and renews them automatically. | A sealed envelope with an official stamp. |
| **Cloudflare tunnel** | A free extra https link to the server that works without a domain. | A back door with its own key. |
| **Grafana** | Screens that show how fast and healthy the services are, plus their logs and traces. | The dashboard of a car. |

## Part 2 - every file and folder

Where: 💻 your Mac · 🤖 GitHub CI · 🖥 the server · 📖 reading only.

### Project root

The first things you see in the repository.

| File | What it is | Why we need it | Where | Without it |
|---|---|---|---|---|
| `README.md` | The front page of the project on GitHub. | Tells anyone what BookKaro is, how to run it and where to learn more. | 📖 reading | People don't know where to start. |
| `.gitignore` | A list of files Git must never save. | Keeps secrets (.env) and build output (target/, node_modules/, dist/) out of GitHub. | 💻 your Mac | Passwords or 500 MB of build files end up on GitHub. |
| `.env.example` | A template of your local settings, with explanations. | You copy it to .env and fill in your own values (Groq key, ports), and choose full or lite mode and whether to download ready-built images. Safe to share because it has no real secrets. | 💻 your Mac | Nobody knows which settings exist. |
| `.env (not in Git)` | Your own local settings and secrets. | Docker Compose reads it automatically. Never uploaded (listed in .gitignore). | 💻 your Mac | Defaults are used: the AI runs in basic mode. |
| `docker-compose.yml` | Describes every container on your Mac: the 6 services, gateway, website, Postgres, Redis, Kafka, and in full mode Grafana, Kafka UI and the AI assistant (plus optional Ollama). Each image is built locally or downloaded from GHCR. | One command (docker compose up -d --build) starts the whole system the same way on every computer. CI uses it for the end-to-end test. | 💻 your Mac | You would start 14 programs by hand, in the right order, with the right settings. |

### backend/ - the six Java services

Java 21 + Spring Boot, built with Maven. One folder per service, plus two shared libraries.

| File | What it is | Why we need it | Where | Without it |
|---|---|---|---|---|
| `backend/pom.xml` | The Maven "parent" file: lists every module and the shared library versions. | Builds all services with the same versions of Spring Boot and friends. | 💻 🤖 🖥 everywhere | Each service drifts to different versions; nothing builds together. |
| `backend/mvnw, mvnw.cmd, .mvn/wrapper/` | The Maven Wrapper: a tiny script that downloads the right Maven version. | You can build without installing Maven yourself (./mvnw test). | 💻 your Mac | You must install exactly the right Maven by hand. |
| `backend/Dockerfile` | The recipe that packs ANY of the six services into an image (which one: --build-arg SERVICE=booking-service). | One recipe instead of six. It compiles on the build machine and produces a small image that runs as a non-root user. | 💻 🤖 🖥 everywhere | No images: nothing can run in Docker or on the server. |
| `backend/.dockerignore` | Files Docker must not copy into the build (target/, .idea). | Faster builds, smaller images, no stale build output inside. | 💻 🤖 🖥 everywhere | Slow builds that may include old compiled files. |
| `backend/common/` | Shared technical code every service uses: security (JWT), error format, outbox + Kafka, service-to-service client, rate limits, metrics. bookkaro-common.yml holds shared settings. | Write the hard plumbing once; each service focuses on its business. | 💻 🤖 🖥 everywhere | Six copies of the same security and messaging code, each slightly different. |
| `backend/contracts/` | The language between services: event classes (BookingConfirmed…) and HTTP client interfaces. | Both sides of a conversation use the same definition, so a change breaks the build instead of production. | 💻 🤖 🖥 everywhere | Services misunderstand each other's messages at runtime. |
| `backend/services/<name>-service/pom.xml` | That service's dependencies. | Each service declares only what it uses, like a separate team would. | 💻 🤖 🖥 everywhere | The service can't be built. |
| `backend/services/<name>-service/README.md` | A one-page summary of the service: its job, its API, its events. | Quick orientation before reading the code. | 📖 reading | You have to read the code to know what the service is for. |
| `…/src/main/java/…` | The code, in the same folders in every service: controller (HTTP), service (business rules), repository (database), entity (tables), dto, event, config. | The actual application. Same layout everywhere: learn one, know all. | 💻 🤖 🖥 everywhere | No application. |
| `…/src/main/resources/application.yml` | The service's settings: its port, database name, and which settings come from environment variables. | The same image runs on your Mac and the server; only the environment changes. | 💻 🤖 🖥 everywhere | The service doesn't know its port or database. |
| `…/src/main/resources/db/migration/` | Flyway migrations: numbered SQL files that create and change the service's tables. | The database structure is versioned with the code and applied automatically at start. | 💻 🤖 🖥 everywhere | Empty database, the service crashes. |
| `…/src/test/java/…` | Unit tests (pure logic), architecture tests (layer rules) and integration tests (*IT, with a real Postgres in Docker). | Proves each service works on its own; CI runs them on every push. | 🤖 GitHub CI | Bugs reach the live site. |

### frontend/ - the website (React)

What people see in the browser. Built into plain HTML/JS files and served by nginx.

| File | What it is | Why we need it | Where | Without it |
|---|---|---|---|---|
| `frontend/package.json, package-lock.json` | The list of JavaScript libraries (React, Vite…) and their exact versions. | npm ci installs exactly the same versions everywhere. | 💻 🤖 🖥 everywhere | Different library versions on every computer. |
| `frontend/vite.config.js` | Settings for Vite, the build tool and dev server. | Builds the site; in dev mode (npm run dev) it sends /api calls to the right service. | 💻 your Mac | No build, no dev server. |
| `frontend/eslint.config.js` | Code style and bug-catching rules for JavaScript. | CI fails on common React mistakes before they ship. | 🤖 GitHub CI | More bugs slip through. |
| `frontend/index.html, public/favicon.svg` | The single HTML page React starts in, and the tab icon. | Every page of the app is drawn inside index.html. | 💻 🤖 🖥 everywhere | Nothing to load the app into. |
| `frontend/src/` | The React code: app/ (layout, routes), features/<area>/ (one folder per screen area), shared/ (API client, components, hooks). | The website itself. | 💻 🤖 🖥 everywhere | No website. |
| `frontend/Dockerfile` | The recipe: build the site with Node, then serve the files with a tiny nginx. | Produces the website image. | 💻 🤖 🖥 everywhere | The website can't run in Docker or on the server. |
| `frontend/nginx.conf` | Settings for the nginx inside the website container. | Sends every unknown address to index.html (so React can handle /movies/7) and caches files with hashed names. | 💻 🤖 🖥 everywhere | Reloading any page except / shows 404. |
| `frontend/version.sh` | Runs when the website container starts and writes /version.json (commit, deploy time). | The footer shows "Live version abc1234 · deployed 2 minutes ago", so you can see your change is live. | 🖥 the server | No way to tell from the site which version runs. |
| `frontend/.dockerignore` | Files Docker must not copy (node_modules, dist). | Faster, cleaner builds. | 💻 🤖 🖥 everywhere | Slow builds. |

### backend/services/gateway-service - the front door

A small Spring Cloud Gateway app that routes every request to the right service. Built with the same backend/Dockerfile as the services.

| File | What it is | Why we need it | Where | Without it |
|---|---|---|---|---|
| `gateway-service/src/main/resources/application.yml` | The routing table: /api/v1/bookings → booking-service, /api/v1/payments → payment-service… plus timeouts, the 2 MB limit and the rate limit (20 requests/second per visitor, counted in Redis). | The browser talks to ONE address; services can move or scale without the browser knowing. | 💻 🤖 🖥 everywhere | The browser would need six addresses and CORS rules. |
| `gateway-service/…/EdgeJwtFilter.java` | Rejects a forged or expired login token with 401 before it reaches any service. Requests without a token pass; each service decides what is public. | Bad requests stop at the door; services still check the token themselves (zero trust). | 💻 🤖 🖥 everywhere | Every service would be hit by junk tokens first. |
| `gateway-service/…/RequestIdFilter.java, RateLimitConfig.java` | Gives each request an X-Request-Id, and decides who 'one visitor' is for the rate limit (the real IP behind Traefik). | One id to search all services' logs; fair limits per visitor. | 💻 🤖 🖥 everywhere | No way to follow one request; one script could flood the API. |

### deploy/docker/ and scripts/

Small helpers.

| File | What it is | Why we need it | Where | Without it |
|---|---|---|---|---|
| `deploy/docker/create-databases.sql` | Creates the six databases (identity_db, booking_db…) in the one Postgres on your Mac. | Database per service, without running six Postgres servers. | 💻 your Mac | Services can't connect: their database doesn't exist. |
| `scripts/ci-changes.sh` | Tells CI which of the 8 images a commit touched, by comparing each image's files with the version the server runs. | A frontend fix rebuilds and restarts only the frontend, not six Java services. | 🤖 GitHub CI | Every push restarts everything: slow deploys and a CPU storm on a small server. |
| `scripts/demo-check.sh` | Pre-flight check before showing the live site: site, database, live version, HTTPS certificate, git status, and pods if ssh works. | No surprises on stage. | 💻 🤖 🖥 everywhere | You find out the site is down while presenting. |
| `scripts/smoke-test.sh` | The end-to-end test. Quick by default (catalog data, login, one authenticated call); --full browses, books, pays, races 20 people for one seat, cancels, refunds, checks notifications and the AI. | Proves the services work TOGETHER. CI runs it on every push; you can run it too. | 🤖 GitHub CI | Each service could pass alone while the whole system is broken. |

### .github/workflows/ci.yml - the robots

GitHub Actions reads this file on every push.

| File | What it is | Why we need it | Where | Without it |
|---|---|---|---|---|
| `.github/workflows/ci.yml` | The pipeline: test each service, test the website, check the Kubernetes files, run the whole system end to end, build and scan 8 images for Intel and ARM, publish them, then write the new version into deploy/kubernetes/production. | Nobody deploys by hand: a green push becomes the live site, a red one changes nothing. | 🤖 GitHub CI | No tests on push, no images, no automatic deploy. |
| `.github/workflows/uptime.yml` | Every 30 minutes GitHub opens the live site from outside: gateway health, the website, the catalog API and the HTTPS certificate's expiry date. | If the server dies, its own monitoring dies with it. An outside check emails you when the site is down. | 🤖 GitHub CI | You learn the site is down when a friend tells you. |

### deploy/kubernetes/ - how the app runs in Kubernetes (server)

Kustomize: a base written once, plus production/ for our server.

| File | What it is | Why we need it | Where | Without it |
|---|---|---|---|---|
| `deploy/kubernetes/base/kustomization.yaml` | The list of all base files. | Kustomize builds them together and puts everything in the namespace bookkaro. | 🖥 the server | Nothing to deploy. |
| `deploy/kubernetes/base/namespace.yaml` | Creates the namespace bookkaro: a named box for our app inside Kubernetes. | Keeps our app separate from the tools (argocd, openbao…). | 🖥 the server | Everything mixed in one space. |
| `deploy/kubernetes/base/config.yaml` | A ConfigMap of shared, non-secret settings: database host, Kafka address, the other services' names. | Services find Postgres, Kafka and each other by name (service discovery). | 🖥 the server | Services can't find each other. |
| `deploy/kubernetes/base/apps/<name>-service.yaml` | For each service: a Service (its fixed name), a Deployment (run it, how much memory, health checks, rolling updates) and for booking/catalog an autoscaler. | Kubernetes knows how to run, check, scale and update each service with zero downtime. | 🖥 the server | The service doesn't run on the server. |
| `deploy/kubernetes/base/data/postgres.yaml, kafka.yaml, redis.yaml` | The database, message line and cache. Postgres and Kafka are StatefulSets with their own disk. | The data stores the services need, with data that survives restarts. | 🖥 the server | Services have nowhere to store data or send events. |
| `deploy/kubernetes/base/apps/frontend.yaml, gateway.yaml` | The website and the front door. | What the browser actually talks to. | 🖥 the server | No website. |
| `deploy/kubernetes/production/kustomization.yaml` | Our server's version of the app: which images (from GHCR, pinned to a commit id), plus the extras below. CI rewrites the 8 newTag: lines. | The one folder Argo CD deploys. Changing a tag here = deploying that version. | 🖥 the server | Argo CD has nothing to deploy. |
| `deploy/kubernetes/production/secrets.yaml` | Two ExternalSecrets: "make Secret bookkaro-secrets from OpenBao bookkaro/app" and the same for the AI settings. | Passwords come from the safe, never from Git. | 🖥 the server | Pods can't start: no passwords. |
| `deploy/kubernetes/production/ingress.yaml` | The door from the internet to the gateway (Traefik), for bookkaro-talha.duckdns.org, with the certificate request and the http→https redirect. | People can open the site. | 🖥 the server | The site is unreachable from the internet. |
| `deploy/kubernetes/production/tunnel.yaml` | A Cloudflare tunnel: a free backup https link. | A working link even without a domain. | 🖥 the server | Only the domain works. |
| `deploy/kubernetes/production/backup.yaml` | A nightly job that dumps all databases, keeping 7 days, and uploads each dump to Oracle Object Storage when BACKUP_UPLOAD_URL is set. | You can restore data after a mistake, even if the whole server is lost. | 🖥 the server | No backups. |

### deploy/argocd/ - what Argo CD installs, in which order

Argo CD reads this folder on the server and keeps the server equal to it.

| File | What it is | Why we need it | Where | Without it |
|---|---|---|---|---|
| `deploy/argocd/root.yaml` | The first page of the rule book: "install everything in deploy/argocd/apps/". Applied once by install.sh. | After this, every change happens through Git. | 🖥 the server | Argo CD knows nothing to install. |
| `deploy/argocd/apps/openbao.yaml` | Installs OpenBao (the password safe) from its Helm chart. | Somewhere safe for secrets on the server. | 🖥 the server | No passwords for the app. |
| `deploy/argocd/apps/external-secrets.yaml` | Installs External Secrets Operator (the helper). | Copies secrets from OpenBao into Kubernetes. | 🖥 the server | Secrets stay locked in OpenBao. |
| `deploy/argocd/apps/cert-manager.yaml` | Installs cert-manager (the Let's Encrypt issuer is in platform/). | Free https certificates that renew themselves. | 🖥 the server | No padlock. |
| `deploy/argocd/apps/platform.yaml` | Installs deploy/argocd/platform/ (the glue below). | Connects ESO to OpenBao and keeps OpenBao unlocked. | 🖥 the server | ESO can't log in to OpenBao. |
| `deploy/argocd/apps/bookkaro.yaml` | Installs the app from deploy/kubernetes/production, last. | The actual deployment of BookKaro. | 🖥 the server | The app is never installed. |
| `deploy/argocd/platform/secret-store.yaml` | How ESO logs in to OpenBao: with its Kubernetes identity, read-only. | No password needed to reach the passwords. | 🖥 the server | ESO can't read secrets. |
| `deploy/argocd/platform/openbao-unsealer.yaml` | A job every 2 minutes that unlocks (unseals) OpenBao after a restart. | The safe opens again by itself after a reboot. | 🖥 the server | After a restart, secrets can't be changed until someone unseals it. |
| `deploy/argocd/platform/cluster-issuer.yaml` | "Get certificates from Let's Encrypt, prove ownership over http." | Tells cert-manager where certificates come from. | 🖥 the server | cert-manager doesn't know whom to ask. |

### deploy/server/ - run once on the server

Shell scripts you run yourself on the server.

| File | What it is | Why we need it | Where | Without it |
|---|---|---|---|---|
| `deploy/server/install.sh` | The one-time setup: firewall, k3s, Helm, Argo CD, hands over to Git, sets up OpenBao, prints your links. Safe to run again. | Turns an empty server into a running BookKaro with one command. | 🖥 the server | Hours of manual installing. |
| `deploy/server/argocd-values.yaml` | Settings for Argo CD: small memory, no extra features, a health rule for app-of-apps. | Argo CD fits on our small server. | 🖥 the server | Argo CD uses more memory than needed. |
| `deploy/server/setup-openbao.sh` | First-time setup of the safe: creates its keys, unlocks it, adds the access rules and random passwords. | Called by install.sh. Saves the master key to ~/.bookkaro/openbao-init.json (back it up!). | 🖥 the server | The safe stays empty and locked. |
| `deploy/server/bao.sh` | Run OpenBao commands as admin without typing the token: bao.sh kv get secret/bookkaro/app. | Read or change a password safely. | 🖥 the server | You would handle the root token by hand. |
| `deploy/server/grafana-cloud.sh` | Connects the services to Grafana Cloud (free): asks for the token, checks it, stores it in OpenBao, restarts the services one by one. | Monitoring that lives outside the server keeps working when the server dies. | 🖥 the server | No traces or metrics on the live site. |
| `deploy/server/dashboards.sh` | Opens Argo CD and OpenBao on the server's localhost for your SSH tunnel. | See the admin screens without putting them on the internet. | 🖥 the server | No easy way to see the dashboards. |

### docs/ - learning material

Read in this order: START_HERE, FILES_EXPLAINED, ARCHITECTURE, then by topic.

| File | What it is | Why we need it | Where | Without it |
|---|---|---|---|---|
| `docs/START_HERE.md` | Run it, first hour, how to read the code, tests, debugging, 2-week plan, exercises. | The entry point for learners. | 📖 reading | - |
| `docs/FILES_EXPLAINED.md` | This page: the ideas from zero and every file. | Nothing is magic. | 📖 reading | - |
| `docs/bookkaro-deploy-handbook.html` | Interactive baby-step guide from an empty Mac to the live site, with every command. | Deploy it yourself, step by step. | 📖 reading | - |
| `docs/how-bookkaro-goes-live.html` | Interactive map of one change travelling to the live site, with what-if scenarios. | Understand the release flow by playing with it. | 📖 reading | - |
| `docs/ARCHITECTURE.md, MICROSERVICES.md, KAFKA.md, …` | Topic guides: architecture (with the HLD picture), how real production works (PRODUCTION_EXPLAINED), microservice patterns, Kafka, payments, Gen AI, React, observability, Kubernetes, CI/CD, production deploy, live notifications, design patterns, decisions (ADRs), interview guide, the monolith-to-microservices story. | Depth on each subject, linked to the code. | 📖 reading | - |
| `docs/api.http` | Every API call, runnable from IntelliJ or VS Code. | Try the API without the website. | 📖 reading | - |
| `docs/images/` | Screenshots used in the README. |  | 📖 reading | - |

### Only on the server (never in Git)

Created by the setup; keep them private.

| File | What it is | Why we need it | Where | Without it |
|---|---|---|---|---|
| `~/bookkaro-platform/.env (server)` | Holds the Groq key only for the first setup; setup-openbao.sh copies it into OpenBao. | Seed the safe once. | 🖥 the server | The setup asks for the key. |
| `~/.bookkaro/openbao-init.json` | OpenBao's master (unseal) key and root token. | The only way to open the safe if everything else is lost. Copy it to your Mac and keep it private. | 🖥 the server | Lose it with the server and every password is gone. |
| `~/.kube/config` | Lets kubectl talk to the cluster as admin. | Created by install.sh. | 🖥 the server | kubectl can't connect. |

## What we removed, and why

To keep one clear way of doing each thing, these were deleted:

- `run.sh`: it only wrapped Docker Compose. Plain `docker compose` commands are what you will use at work.
- `compose.ollama.yml`: merged into `docker-compose.yml` as the `ollama` profile.
- Local Kubernetes (`k8s/overlays/local`, `local-ai`, `ghcr`, `k8s/components/ai`, `demo-secrets`, `k8s/optional/`, `scripts/k8s-up.sh`, `k8s-down.sh`): Kubernetes now lives only on the server; your Mac uses Docker Compose.
- `.github/dependabot.yml`: automatic dependency-update pull requests were noise for a learning project.
- Docs merged: `RUNNING_LOCALLY` and `LEARNING_PATH` into `START_HERE`, `TESTING_AND_CI` into `CI_CD`, `PRODUCTION_DEPLOY_SIMPLE` into the handbook.

