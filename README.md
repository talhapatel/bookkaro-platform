# BookKaro Platform 🎬

A **BookMyShow-style movie ticketing platform** built as a one-stop learning project for
**Full-Stack Java + Gen AI engineers**.

- **Backend:** Java 21 · Spring Boot 4 · Spring Data JPA · Spring Security (JWT) · Flyway · PostgreSQL · Redis · Kafka · Resilience4j
- **Gen AI:** Spring AI 2 · Ollama (local, free) *or* OpenAI · RAG with pgvector · tool calling · chat memory · structured output · MCP server
- **Frontend:** React 19 · Vite · React Router · TanStack Query · Tailwind CSS
- **Architecture:** a **modular monolith** with strict module boundaries, events + transactional outbox — designed to be split into microservices later

| Browse | Seat selection | Ticket + AI assistant |
|---|---|---|
| ![home](docs/images/home.png) | ![seats](docs/images/seat-selection.png) | ![ticket](docs/images/ticket-and-assistant.png) |

---

## 1. Run it (one command)

You only need **Docker Desktop** (give it 4 GB RAM, 8 GB with AI).

```bash
cd bookkaro-platform
./run.sh            # lean & fastest: app + Postgres + Redis + Kafka
./run.sh --ai-groq  # + AI, FREE cloud API (fast)  |  --ai-native (Ollama app, GPU)  |  --ai (Ollama in Docker, CPU)
./run.sh --obs      # + Grafana
./run.sh --clean    # if you get "port is already allocated": clears old containers first
```

| What | URL |
|---|---|
| Web app | http://localhost:3000 |
| Swagger / OpenAPI | http://localhost:8080/swagger-ui.html |
| Grafana (with `--obs`) | http://localhost:3001 |
| Kafka UI (optional) | `docker compose --profile tools up -d` → http://localhost:8085 |

**How long?** First run ~5–12 min (downloads + build), afterwards ~1 min. Details, port-error fixes and
clean-up commands: **[docs/RUNNING_LOCALLY.md](docs/RUNNING_LOCALLY.md)**.

Stop: `./run.sh stop` · fresh start: `./run.sh reset && ./run.sh` · logs: `./run.sh logs`

### Dummy data (created automatically)

| | |
|---|---|
| **Customer** | `demo@bookkaro.dev` / `Demo@1234` (also `priya@bookkaro.dev` / `Priya@1234`) |
| **Admin** | `admin@bookkaro.dev` / `Admin@1234` |
| **Cities** | Mumbai, Delhi, Bengaluru, Pune, Hyderabad — 10 cinemas, 20 screens (Standard, IMAX, Dolby) |
| **Movies** | 13 real, well-known movies (RRR, 3 Idiots, Dangal, KGF 2, Kantara, Interstellar...) in 8 languages; real posters with an optional free TMDB key |
| **Shows** | 4 shows a day per screen for the next 4 days (topped up on every start) |
| **Coupons** | `FIRST50` (50% up to ₹150) · `WEEKEND20` · `FLAT100` |
| **Test card** | `4111 1111 1111 1111` succeeds · `4000 0000 0000 0002` is declined |
| **Test UPI** | `success@bookkaro` succeeds · `failure@bookkaro` is declined |
| **Real sandboxes** | add Razorpay / Stripe **test** keys to `.env` → see [docs/PAYMENTS.md](docs/PAYMENTS.md) |
| **Real posters** | add a free `TMDB_API_KEY` to `.env` (themoviedb.org → Settings → API). Without it you get generated posters |

Already ran an older version? The demo catalog is created only on an empty database: `./run.sh reset && ./run.sh` to get the new movies.

### Or run it on Kubernetes

Enable Kubernetes in Docker Desktop, then `scripts/k8s-up.sh` → http://localhost:30080.
Beginner explanation of every piece: [docs/KUBERNETES.md](docs/KUBERNETES.md).

---

## 2. A 10-minute guided tour

> In the app, click the **?** icon at the right end of the header: a Help page with demo logins, **16 hands-on
> scenarios** (seat race, declined card, hold expiry, refunds, AI booking, MCP...) and a table of
> **which screen uses which system design concept**.

1. Pick a **city** in the top bar → the home page lists movies *now showing* there. Filter by language/genre.
2. Search in plain English: *"funny hindi movie in Pune"* → the AI turns it into structured filters (**structured output**).
3. Open a movie → **Book tickets** → choose a date and a showtime.
4. Pick seats. Apply `FIRST50`. Watch the bill update live (**pricing pipeline**).
5. Click **Pay** → sign in with the demo account → your seats are **held for 8 minutes** (see the timer).
6. Pay with the **declined card** first → the booking stays on hold, you get a notification, retry with UPI.
7. The booking turns **CONFIRMED** a moment later — that is the **saga** finishing via events.
8. Open the bell 🔔 — notifications were produced by a module that only *listens to events*.
9. Ask the ✨ assistant (start with `./run.sh --ai-groq`, free): *"Book 2 seats for RRR tomorrow evening"* → it finds the show,
   **holds the best seats** and shows a yellow card → press **Confirm & pay** (or type "yes"). The AI prepares,
   *you* confirm (**human in the loop**). Also try *"Refund if I cancel 5 hours before?"* (**RAG**) and *"Cancel my latest booking"*.
10. Sign in as **admin** → schedule a show (try an overlapping one → 409), cancel a show → every booking is refunded automatically.

Bonus: run `scripts/smoke-test.sh` to fire 20 parallel requests at the same seat — exactly **one** wins.

---

## 3. Project structure

```
bookkaro-platform/
├── run.sh                      # one-command start: ./run.sh [--ai|--ai-groq|--ai-gemini|--ai-native] [--obs] [--clean] | stop | reset | logs
├── docker-compose.yml          # lean stack: postgres(pgvector) · redis · kafka · backend · frontend
├── compose.ai.yml / compose.observability.yml / compose.dev-ports.yml   # optional add-ons
├── backend/                    # Maven multi-module (modular monolith)
│   ├── shared/bookkaro-common  # shared kernel: errors, JWT security, outbox, idempotency, caching
│   ├── modules/
│   │   ├── identity/  {identity-api, identity-core}       users, register/login
│   │   ├── catalog/   {catalog-api,  catalog-core}        cities, cinemas, screens, seats, movies, shows
│   │   ├── booking/   {booking-api,  booking-core}        seat inventory, holds, pricing, coupons, refunds
│   │   ├── payment/   {payment-api,  payment-core}        payment gateways, refunds
│   │   ├── notification/notification-core                 email/SMS/in-app from events
│   │   └── assistant/assistant-core                       Spring AI: RAG, tools, memory, MCP
│   └── app/bookkaro-app        # the ONE deployable: wires modules, config, demo data, architecture tests
├── frontend/                   # React app, feature folders (auth, movies, booking, payment, assistant, admin)
├── k8s/                        # Kubernetes: Kustomize base + overlays (local, local-ai) + optional Gateway API
├── docs/                       # ← start here to learn
└── scripts/smoke-test.sh       # end-to-end API test incl. concurrency
```

Every business module has the **same folders inside** — the layout most Spring teams use, so you always
know where to look ([docs/CODE_STRUCTURE.md](docs/CODE_STRUCTURE.md) explains each folder and "where is X?"):

```
<module>-api/   ...<module>/api/      the module's public contract: interfaces + event records (other modules use ONLY this)
<module>-core/  ...<module>/
├── controller/    REST endpoints (+ their request records)          HTTP in/out, no business logic
├── service/       business use cases (@Service, @Transactional)     the code you read first
├── repository/    Spring Data JPA interfaces / JDBC stores          database access
├── entity/        JPA entities + enums                              the data and its own small rules
├── dto/           response records (views) returned to the UI       never return entities
├── event/         listeners for other modules' events               the module reacting to the world
├── scheduler/     @Scheduled background jobs                        (booking, payment)
├── rules/         pure business rules (pricing, refunds, best seats) no Spring, easy to unit test (booking)
└── config/        Spring configuration + properties
    resources/db/migration/<module>/                                  Flyway scripts for the module's OWN schema
```
Feature folders only where a module needs them: `payment/gateway`, `notification/channel`,
`assistant/{rag,tools,mcp}`. Each module folder has a short `README.md`.

---

## 4. Learn from it

| Read | You will learn |
|---|---|
| [docs/RUNNING_LOCALLY.md](docs/RUNNING_LOCALLY.md) | how long each mode takes, fixing port errors, clean-up commands |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | modular monolith, module boundaries, data ownership, events, the booking saga |
| [docs/DESIGN_PATTERNS.md](docs/DESIGN_PATTERNS.md) | 30+ patterns, each with *where it is in the code* and *why* — in simple words |
| [docs/GEN_AI.md](docs/GEN_AI.md) | LLMs, RAG, embeddings, tool calling, memory, structured output, MCP, guardrails |
| [docs/MICROSERVICES_MIGRATION.md](docs/MICROSERVICES_MIGRATION.md) | how to split this into microservices step by step |
| [docs/PAYMENTS.md](docs/PAYMENTS.md) | real payment sandboxes (Razorpay, Stripe), signatures, webhooks, reconciliation |
| [docs/KUBERNETES.md](docs/KUBERNETES.md) | Kubernetes from zero, running BookKaro on a local cluster, 10 hands-on experiments |
| [docs/TESTING_AND_CI.md](docs/TESTING_AND_CI.md) | test pyramid, Testcontainers integration tests, GitHub Actions pipeline |
| [docs/OBSERVABILITY.md](docs/OBSERVABILITY.md) | logs, metrics, traces with OpenTelemetry + Grafana; alerts worth having |
| [docs/LEARNING_PATH.md](docs/LEARNING_PATH.md) | a 2-week study plan + interview questions answered with this code |
| [docs/api.http](docs/api.http) | every API call, runnable from IntelliJ / VS Code |

---

## 5. Developing without Docker for the app

Run only the infrastructure in Docker and the code from your IDE (hot reload, debugger):

```bash
docker compose -f docker-compose.yml -f compose.dev-ports.yml up -d postgres   # Postgres on localhost:15432
cd backend && DB_URL=jdbc:postgresql://localhost:15432/bookkaro ./mvnw -q install -DskipTests \
  && DB_URL=jdbc:postgresql://localhost:15432/bookkaro ./mvnw spring-boot:run -pl app/bookkaro-app
#   (or run BookKaroApplication from IntelliJ with DB_URL set)
cd frontend && npm install && npm run dev   # http://localhost:5173 (proxies /api to :8080)
```

Defaults for IDE runs: in-process events (no Kafka needed), in-memory cache (no Redis needed), AI off.
See [docs/RUNNING_LOCALLY.md](docs/RUNNING_LOCALLY.md) for Redis/Kafka from the IDE.

Tests: `cd backend && ./mvnw test` (unit + architecture, no Docker) · `./mvnw verify` (+ Testcontainers
integration tests, needs Docker) · `cd frontend && npm test`. CI runs all of them on every push
(`.github/workflows/ci.yml`).

---

## 6. Production readiness — honest status

| Area | Status |
|---|---|
| Architecture, data ownership, events, saga, idempotency, concurrency | ✅ done |
| Unit, architecture and Testcontainers integration tests; CI with image scan; Dependabot | ✅ done |
| Metrics, tracing, correlated + JSON logs, health probes | ✅ done |
| Runs as several instances (cluster lock for jobs, Redis rate limiter, chat memory in Postgres, outbox `SKIP LOCKED`) | ✅ done |
| Login brute-force protection, rate-limited AI endpoints | ✅ done |
| Real payment providers (Razorpay + Stripe test mode), webhooks, reconciliation, refunds | ✅ done |
| Refresh tokens / httpOnly cookies, asymmetric JWT keys (JWKS), secrets manager | ⏳ next |
| Kubernetes manifests (Kustomize, probes, HPA, PDB) validated in CI | ✅ done |
| Image publishing to a registry, staging deploy (GitOps with Argo CD) | ⏳ next |
| Load tests (Gatling/k6), DB backups and restore drills | ⏳ next |
