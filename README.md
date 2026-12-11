# BookKaro Platform 🎬

A **BookMyShow-style movie ticketing platform** and a **one-stop learning project for full-stack engineers**:
Java microservices, Kafka, React, Gen AI, Docker, Kubernetes and CI/CD - every decision explained, interview-ready.

- **Backend:** Java 21 · Spring Boot 4 · **6 microservices** · Spring Data JPA · Spring Security (JWT) · Flyway · PostgreSQL (database per service) · **Kafka** · Redis · Resilience4j
- **Gateway & platform:** Spring Cloud Gateway (JWT check, Redis rate limit) · Docker Compose · Kubernetes (k3s, Kustomize) · Traefik ingress + cert-manager · Argo CD · OpenBao · GitHub Actions → GHCR
- **Gen AI:** Spring AI 2 · free Groq / Gemini APIs or local Ollama · RAG with pgvector · tool calling · chat memory · structured output · MCP server
- **Frontend:** React 19 · Vite · React Router · TanStack Query · Tailwind CSS

| Browse | Seat selection | Ticket + AI assistant |
|---|---|---|
| ![home](docs/images/home.png) | ![seats](docs/images/seat-selection.png) | ![ticket](docs/images/ticket-and-assistant.png) |

### Architecture at a glance (HLD)

![BookKaro high-level architecture: browser → DNS → ingress → API gateway → microservices → databases and Kafka](docs/images/hld.svg)

**One request, step by step:** **1** browser → DuckDNS turns the name into the server's IP → **2** Ingress (Traefik) handles
HTTPS → **3** API gateway (Spring Cloud Gateway) checks the token, reads the URL and picks the service → **4** that microservice does the work → **5** it
reads/writes its **own** database and tells others through Kafka. Full walkthrough: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md#0-high-level-design-hld---the-whole-system-in-one-picture).
How a big company would run the same design (CDN, 3 zones, replicas, autoscaling, DR): [docs/PRODUCTION_EXPLAINED.md](docs/PRODUCTION_EXPLAINED.md).

> **New here? Read [docs/START_HERE.md](docs/START_HERE.md)** - run it, play, then read the code in the right order.

---

## 1. Run it

You only need **Docker Desktop** (Settings → Resources → Memory **8 GB**, 12 GB with local AI).
New to Docker or Kubernetes? **[docs/FILES_EXPLAINED.md](docs/FILES_EXPLAINED.md)** explains the ideas and every file.

```bash
git clone https://github.com/talhapatel/bookkaro-platform.git && cd bookkaro-platform
cp .env.example .env            # your settings; for the AI assistant add a free Groq key (see the file)
docker compose up -d --build    # gateway, 6 services, Postgres, Redis, Kafka (+ Grafana, Kafka UI: full mode)
```

**Faster ways** (both are switches in `.env`, explained in `.env.example`):
- **Don't build at all:** set `IMAGE_PREFIX=ghcr.io/talhapatel/` and `IMAGE_TAG=main`, then
  `docker compose pull && docker compose up -d` downloads the images CI already built (~2 min). Rebuild only what you
  change: `docker compose up -d --build booking-service`.
- **Lite mode:** comment out `COMPOSE_PROFILES=full` (and the two OTEL lines) to skip the AI assistant, Grafana and
  Kafka UI: about 1.5 GB less memory.

| What | URL |
|---|---|
| Web app (and the whole API through the gateway) | http://localhost:3000 |
| Swagger UI per service | http://localhost:3000/swagger/booking/swagger-ui.html (identity, catalog, booking, payment, notification, assistant) |
| Grafana (traces across services, metrics, logs) | http://localhost:3001 |
| Kafka UI (watch the events) | http://localhost:8090 |

First build ~5-10 min (the Java code is compiled once for all services), afterwards 1-2 min. One Compose file runs it all.
Status: `docker compose ps` · logs: `docker compose logs -f booking-service` · stop: `docker compose stop` ·
fresh start: `docker compose down -v && docker compose up -d --build` · AI on your own computer instead of Groq:
`COMPOSE_PROFILES=full,ollama` in `.env` (see `.env.example`). Fixes: [docs/START_HERE.md](docs/START_HERE.md#3-when-something-goes-wrong).

**Free public demo, run like production** on an Oracle Cloud Always Free VM: **k3s Kubernetes + GitOps (Argo CD) +
secrets in OpenBao (Vault)**. `git push` deploys, `git revert` rolls back →
**https://bookkaro-talha.duckdns.org** · [docs/PRODUCTION_DEPLOY.md](docs/PRODUCTION_DEPLOY.md) ·
step by step for beginners: `docs/bookkaro-deploy-handbook.html` (open in a browser)

```
git push ─► CI: test, build images (amd64 + arm64) ─► GHCR ─► CI commits the new version to deploy/kubernetes/production
                                                                  │
Oracle VM (k3s):  Argo CD pulls git ─► rolls out ─► gateway ─► 6 services   ◄── secrets: OpenBao ─► External Secrets
```

### Dummy data (created automatically, each service seeds its own)

| | |
|---|---|
| **Customer** | `demo@bookkaro.dev` / `Demo@1234` (also `priya@bookkaro.dev` / `Priya@1234`) |
| **Admin** | `admin@bookkaro.dev` / `Admin@1234` |
| **Cities** | Mumbai, Delhi, Bengaluru, Pune, Hyderabad — 10 cinemas, 20 screens (Standard, IMAX, Dolby) |
| **Movies** | 13 real, well-known movies (RRR, 3 Idiots, Dangal, KGF 2, Kantara, Interstellar...) with poster links |
| **Shows** | 4 shows a day per screen for the next 4 days (topped up on every start) |
| **Coupons** | `FIRST50` (50% up to ₹150) · `WEEKEND20` · `FLAT100` |
| **Test card** | `4111 1111 1111 1111` succeeds · `4000 0000 0000 0002` is declined |
| **Test UPI** | `success@bookkaro` succeeds · `failure@bookkaro` is declined |
| **Real sandboxes** | Razorpay / Stripe **test** keys in `.env` → [docs/PAYMENTS.md](docs/PAYMENTS.md) |

---

## 2. A 10-minute guided tour

> In the app, click the **?** in the header: demo logins, **16 hands-on scenarios** and a table of
> **which screen uses which system design concept**.

1. Pick a **city** → movies *now showing* there (catalog-service, cached).
2. Search *"funny hindi movie in Pune"* → the AI turns it into structured filters (**structured output**).
3. Open a movie → **Book tickets** → a showtime → pick seats (booking-service's **own copy** of the show, built from Kafka events).
4. Apply `FIRST50`, watch the bill (**pricing rules**). **Pay** → seats **held for 8 minutes**.
5. Pay with the **declined card**, then UPI → the booking turns **CONFIRMED** a moment later: payment-service published
   `PaymentSucceeded`, booking-service confirmed - a **saga over Kafka**.
6. The bell 🔔 updates and a toast pops up **the moment** the booking is confirmed: notification-service only *listens
   to events* and pushes them to your open tab with **Server-Sent Events** ([REALTIME_NOTIFICATIONS.md](docs/REALTIME_NOTIFICATIONS.md)).
7. Ask the ✨ assistant (needs a Groq key in `.env`, or the Ollama profile): *"Book 2 seats for RRR tomorrow evening"* → it holds the best seats and
   shows a card → **Confirm & pay**. The AI prepares, *you* confirm (**human in the loop**).
8. As **admin**: schedule a show (overlap → 409), cancel a show → every booking is refunded automatically.

Bonus: `scripts/smoke-test.sh --full` fires 20 parallel requests at one seat — exactly **one** wins.

---

## 3. Project structure

```
bookkaro-platform/
├── docker-compose.yml        runs everything on your computer (+ full mode and optional Ollama AI: see .env.example)
├── .env.example              your local settings template (copy to .env)
├── backend/                  Maven multi-module
│   ├── common/               shared technical library (security, errors, outbox + Kafka, ServiceClient, metrics)
│   ├── contracts/            events + HTTP clients = what services say to each other
│   └── services/             identity · catalog · booking · payment · notification · assistant  (-service)
│                             + gateway-service: the API gateway (Spring Cloud Gateway, routing table in application.yml)
├── frontend/                 React app: app/, features/<area>/, shared/ (api, components, hooks, hoc)
├── deploy/                   everything about running it (see deploy/README.md)
│   ├── kubernetes/           the app on Kubernetes: base/ + production/
│   ├── argocd/               what Argo CD installs on the server
│   ├── server/               one-time server setup and admin scripts
│   └── docker/               local Postgres init script
├── scripts/                  CI and test helpers (smoke-test.sh, demo-check.sh, ci-changes.sh)
├── .github/                  CI/CD pipeline (workflows/ci.yml)
└── docs/                     ← start here to learn
```

Every service has the **same folders** (`controller/ service/ repository/ entity/ dto/ event/ config/`) —
learn one, know them all: [docs/CODE_STRUCTURE.md](docs/CODE_STRUCTURE.md).

---

## 4. Learn from it

| Read | You will learn |
|---|---|
| ⭐ [START_HERE.md](docs/START_HERE.md) | run it, fix problems, first hour, reading order, tests, IDE setup, 2-week plan, exercises |
| ⭐ [FILES_EXPLAINED.md](docs/FILES_EXPLAINED.md) | Docker, Kubernetes and deployment from zero, and **what every file is for** |
| [DEMO_SCRIPT.md](docs/DEMO_SCRIPT.md) | a 10-minute live demo: push a change, watch only that part deploy, prove it's live, roll back (+ `scripts/demo-check.sh`) |
| [PRODUCTION_EXPLAINED.md](docs/PRODUCTION_EXPLAINED.md) | how real production works vs ours, uptime monitor, off-server backups, **runbook when the site is down** |
| [ARCHITECTURE.md](docs/ARCHITECTURE.md) | the 6 services, **why these boundaries**, the **database schema of each**, how they work together (saga) |
| [MICROSERVICES.md](docs/MICROSERVICES.md) | every building block: API gateway, **service discovery (why no Eureka)**, clients, circuit breakers, outbox, saga, security, config, tests |
| [KAFKA.md](docs/KAFKA.md) | Kafka from zero with BookKaro's real use cases: topics, keys, consumer groups, guarantees, failures |
| [PRODUCTION_DEPLOY.md](docs/PRODUCTION_DEPLOY.md) | production-style on the free server: k3s, service discovery, **GitOps with Argo CD**, secrets in **OpenBao (Vault)**, HTTPS |
| [bookkaro-deploy-handbook.html](docs/bookkaro-deploy-handbook.html) · [how-bookkaro-goes-live.html](docs/how-bookkaro-goes-live.html) | interactive: every deployment step with commands · one change travelling to the live site |
| [REALTIME_NOTIFICATIONS.md](docs/REALTIME_NOTIFICATIONS.md) | Live notifications with Server-Sent Events: SSE vs polling vs WebSocket, gateway settings, scaling |
| [DECISIONS.md](docs/DECISIONS.md) | **why and how** we did it: 27 decisions with their trade-offs (ADRs) |
| [MONOLITH_TO_MICROSERVICES.md](docs/MONOLITH_TO_MICROSERVICES.md) | how the modular monolith was split (Strangler Fig) - a great interview story |
| [CODE_STRUCTURE.md](docs/CODE_STRUCTURE.md) | where everything is, one request followed through the code |
| [DESIGN_PATTERNS.md](docs/DESIGN_PATTERNS.md) | 40+ patterns, each with *where it is in the code* and *why* |
| [REACT_FOR_BACKEND_ENGINEERS.md](docs/REACT_FOR_BACKEND_ENGINEERS.md) | React for Java devs: hooks, context, memo/useCallback, HOC, error boundaries, lazy, portals, React Query |
| [GEN_AI.md](docs/GEN_AI.md) | LLMs, RAG, embeddings, tool calling, memory, structured output, MCP, guardrails, free model options |
| [PAYMENTS.md](docs/PAYMENTS.md) | real payment sandboxes (Razorpay, Stripe), signatures, webhooks, reconciliation |
| [KUBERNETES.md](docs/KUBERNETES.md) | Kubernetes from zero, BookKaro on our server's cluster, hands-on experiments |
| [CI_CD.md](docs/CI_CD.md) | the pipeline job by job, the tests and what each proves, GHCR, GitOps deploy |
| [OBSERVABILITY.md](docs/OBSERVABILITY.md) | logs, metrics, traces across services with OpenTelemetry + Grafana |
| ⭐ [INTERVIEW_GUIDE.md](docs/INTERVIEW_GUIDE.md) | 2-minute pitch, Q&A by topic, "design BookMyShow", STAR stories |
| [api.http](docs/api.http) | every API call, runnable from IntelliJ / VS Code |

---

## 5. Developing from your IDE

```bash
docker compose up -d postgres db-init redis kafka              # only the infrastructure
# IntelliJ: open backend/ as a Maven project, run e.g. BookingServiceApplication with
#   DB_PORT=15432;REDIS_PORT=16379;KAFKA_BOOTSTRAP=localhost:19094      (ports 8081-8086, one per service)
cd frontend && npm install && VITE_DIRECT=true npm run dev     # http://localhost:5173
```

Tests: `cd backend && ./mvnw test` (unit + architecture) · `./mvnw verify` (+ Testcontainers integration tests,
needs Docker) · `./mvnw -pl services/booking-service -am verify` (one service) · `cd frontend && npm test` ·
`scripts/smoke-test.sh` (end-to-end, against the running system). CI runs all of them ([docs/CI_CD.md](docs/CI_CD.md)).

---

## 6. Production readiness — honest status

| Area | Status |
|---|---|
| Microservices with database per service, API gateway, Kafka events, outbox, saga, idempotency, concurrency | ✅ done |
| Service-to-service calls with timeouts, circuit breakers and service tokens | ✅ done |
| Per-service unit, architecture and Testcontainers tests; end-to-end test in CI; image scan | ✅ done |
| Metrics, distributed tracing, correlated + JSON logs, health probes | ✅ done |
| Multi-instance safe (cluster lock for jobs, Redis rate limiter, chat memory in Postgres, outbox `SKIP LOCKED`) | ✅ done |
| Real payment providers (Razorpay + Stripe test mode), webhooks, reconciliation, refunds | ✅ done |
| Kubernetes manifests (Kustomize, probes, HPA, init containers) validated in CI; images published to GHCR | ✅ done |
| GitOps deploy with Argo CD, multi-arch images pinned by commit SHA, secrets in OpenBao via External Secrets, HTTPS on a domain, nightly DB backups, live version in the footer | ✅ done |
| Live notifications pushed to the browser (Server-Sent Events) | ✅ done |
| Contract tests (Pact), Kafka dead-letter topics, schema registry | ⏳ next |
| Refresh tokens / httpOnly cookies, asymmetric JWT keys (JWKS), mTLS, NetworkPolicies, KMS auto-unseal | ⏳ next |
| Multi-node cluster, canary releases, load tests, off-server backups | ⏳ next |
