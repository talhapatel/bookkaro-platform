# Start here 👋

BookKaro is a BookMyShow-style movie ticketing platform built to **learn full-stack engineering end to end**:
Java/Spring Boot microservices, Kafka, Postgres, React, Gen AI (Spring AI), Docker, Kubernetes and CI/CD -
with every decision explained. This page takes you from zero to "it runs on my computer and I understand it".

> **Never used Docker or Kubernetes?** Read [FILES_EXPLAINED.md](FILES_EXPLAINED.md) first: it explains the ideas
> from zero and what every file in this project is for. Putting it online: `docs/bookkaro-deploy-handbook.html`.

## 1. What you need

| Tool | Why | Check |
|---|---|---|
| Docker Desktop (Settings → Resources → Memory **8 GB**, 12 GB with local AI) | runs every part of the app | `docker info` |
| Git | get the code | `git --version` |
| *(optional)* Java 21 + IntelliJ | run/debug services yourself | `java -version` |
| *(optional)* Node 22 | run the React app in dev mode | `node -v` |

## 2. Run it

```bash
git clone https://github.com/talhapatel/bookkaro-platform.git
cd bookkaro-platform
cp .env.example .env        # your local settings (optional: add a free Groq key for the AI, see below)
docker compose up -d --build
```

The first start takes **10–25 minutes** (it downloads ~3 GB of images and builds 6 Java services); after that
**1–2 minutes**. `-d` means "in the background", `--build` means "rebuild what changed".

Wait until the services answer (about a minute after the command returns), then open **http://localhost:3000**:
`demo@bookkaro.dev` / `Demo@1234` (admin: `admin@bookkaro.dev` / `Admin@1234`).

| What | Where |
|---|---|
| The app and the whole API (through the gateway) | http://localhost:3000 |
| Swagger UI per service | http://localhost:3000/swagger/booking/swagger-ui.html (identity, catalog, booking, payment, notification, assistant) |
| Grafana: traces, metrics, logs | http://localhost:3001 |
| Kafka UI: watch the events | http://localhost:8090 |

### Everyday commands

| Command | What it does |
|---|---|
| `docker compose ps` | list the containers and their state |
| `docker compose logs -f booking-service` | follow one service's log (Ctrl+C to leave); without a name: all |
| `docker compose up -d --build booking-service` | rebuild and restart one service after changing its code |
| `docker compose pull && docker compose up -d` | with `IMAGE_PREFIX`/`IMAGE_TAG` in `.env`: use the images CI built, no build on your Mac (~2 min) |
| `docker compose stop` / `docker compose start` | stop / start again, **keeping** the data |
| `docker compose down -v` | remove everything **including the data** (fresh demo data next start) |

### The AI assistant

| | Groq (recommended) | Ollama (on your computer) |
|---|---|---|
| Where the model runs | Groq's cloud, free tier | in Docker on your computer |
| Speed | ⚡ 1–3 s per answer | 10–60 s (Docker on a Mac has no GPU) |
| Setup in `.env` | `AI_CHAT_PROVIDER=openai` and `GROQ_API_KEY=gsk_...` (free key: https://console.groq.com/keys) | `AI_CHAT_PROVIDER=ollama` and `AI_PROVIDER_LABEL=ollama` |
| Start with | `docker compose up -d --build` | `COMPOSE_PROFILES=full,ollama` in `.env`, then `docker compose up -d --build` |

Nothing set? The assistant still works in **basic mode** (rules instead of AI). After changing `.env`, run the
start command again. Groq speaks the OpenAI API, so Spring AI uses its OpenAI client with Groq's address - no code
change. The chat text goes to Groq: fine for demo data. Slow Ollama? Pick `qwen2.5:0.5b` in the chat header.

## 3. When something goes wrong

| You see | Why | Fix |
|---|---|---|
| `Cannot connect to the Docker daemon` | Docker Desktop is not running | open Docker Desktop, wait for the whale to stop moving |
| `Bind for 127.0.0.1:3000 failed: port is already allocated` | another program or project uses the port | `lsof -nP -iTCP:3000 -sTCP:LISTEN` shows who; stop it, or set `UI_PORT=3005` in `.env` (same idea for 3001, 8090, 8081-8086, 15432, 16379, 19094) |
| page says "Cannot reach BookKaro" / 502 | services still starting (Java takes ~1 min) | `docker compose ps`; wait; `docker compose logs -f <service>` |
| a service keeps restarting, `exited (137)` | out of memory | give Docker more memory (8–12 GB) |
| seat map empty right after the first start | booking-service is still reading the shows from Kafka | wait ~30 s and reload |
| assistant says "basic mode" | no AI configured, or Ollama still downloading | set up `.env` (above); `docker compose logs -f ollama-init` |
| Docker CPU at 800-1000 % | Ollama answering on the CPU | use Groq, or a smaller model |
| old data / weird state | data from earlier runs | `docker compose down -v && docker compose up -d --build` |

Clean up disk space (when things are really messed up): `docker compose down -v`, then `docker builder prune -f`
(the next build is slower again). Don't run `docker system prune -a` routinely: it deletes the caches that make
starts fast.

## 4. Your first hour

1. **Play** (15 min) - click the **?** in the header. Do scenarios 1-5: book a ticket, pay with the declined card then
   UPI, race for a seat, cancel for a refund. Each scenario says which system design concept you just saw.
2. **See the architecture** (15 min) - read [ARCHITECTURE.md](ARCHITECTURE.md) sections 0-2: the HLD picture, the six services and why they are cut that way. Then [PRODUCTION_EXPLAINED.md](PRODUCTION_EXPLAINED.md) for how it would run at real scale.
3. **Watch the events** (10 min) - open Kafka UI at http://localhost:8090, book and pay again, and watch
   `payment-events` → `booking-events` (that is the saga!).
4. **Follow one request in the code** (20 min) - [CODE_STRUCTURE.md §4](CODE_STRUCTURE.md#4-follow-one-request-through-the-code-pay-for-my-booking)
   "Pay for my booking": open each file it names.

## 5. How to read the code (in this order)

| # | Read | You learn |
|---|---|---|
| 1 | `backend/services/identity-service` | the smallest service: controller → service → repository → entity, JWT |
| 2 | `backend/services/catalog-service` | a normal CRUD + read-heavy service: caching, admin APIs, publishing events |
| 3 | `backend/services/booking-service` | the hard one: concurrency, holds, pricing rules, saga, projections |
| 4 | `backend/services/payment-service` | external providers, webhooks, an HTTP call to another service, compensation |
| 5 | `backend/services/notification-service` | a pure event consumer, live push with Server-Sent Events |
| 6 | `backend/common` | what every service gets for free: security, outbox, Kafka, ServiceClient |
| 7 | `backend/contracts` | the language between services |
| 8 | `gateway/default.conf.template` | how one URL finds its service |
| 9 | `backend/services/assistant-service` | Gen AI: tools, RAG, MCP, human-in-the-loop ([GEN_AI.md](GEN_AI.md)) |
| 10 | `frontend/src` | React, explained for backend devs ([REACT_FOR_BACKEND_ENGINEERS.md](REACT_FOR_BACKEND_ENGINEERS.md)) |
| 11 | `deploy/kubernetes/`, `deploy/argocd/`, `.github/workflows/ci.yml` | deployment and CI/CD ([KUBERNETES.md](KUBERNETES.md), [CI_CD.md](CI_CD.md), [PRODUCTION_DEPLOY.md](PRODUCTION_DEPLOY.md)) |

Every service has the same folders, so after #1 the others are quick ([CODE_STRUCTURE.md](CODE_STRUCTURE.md)).

## 6. Run the tests

```bash
cd backend
./mvnw test                                        # unit + architecture tests (no Docker needed), all services
./mvnw verify                                      # + integration tests with a real Postgres (needs Docker)
./mvnw -pl services/booking-service -am verify     # just one service (and the libraries it uses)
cd ../frontend && npm ci && npm test && npm run lint
cd .. && scripts/smoke-test.sh                      # end-to-end against the running system (start it first)
```

What each kind of test proves: [CI_CD.md §2](CI_CD.md#2-the-tests-what-each-kind-proves).

## 7. Run a service from IntelliJ (debugging)

1. Open the `backend` folder in IntelliJ as a Maven project (it finds all modules).
2. Start only the infrastructure in Docker: `docker compose up -d postgres db-init redis kafka`
3. Run e.g. `BookingServiceApplication` with environment variables
   `DB_PORT=15432;REDIS_PORT=16379;KAFKA_BOOTSTRAP=localhost:19094` (Postgres, Redis and Kafka are published on
   these unusual ports so they never clash with your own installs). Each service has its own port 8081-8086.
4. Frontend: `cd frontend && npm install && VITE_DIRECT=true npm run dev` → http://localhost:5173
   (Vite sends each `/api/v1/...` prefix straight to the right port - the gateway's table, see `vite.config.js`).

## 8. Your first change (exercise)

Add a coupon `STUDENT25` (25% off, max Rs 120):
1. `booking-service/.../booking/demo/DemoOffersSeeder.java` - copy the `FIRST50` line and change it.
2. `docker compose up -d --build booking-service`, go to seat selection, apply `STUDENT25`.
3. Bonus: write a test in `PricingEngineTest` for it. Bonus 2: explain why the coupon lives in booking-service and
   not in payment-service (hint: [ARCHITECTURE.md §2](ARCHITECTURE.md#2-why-these-six-services-business-boundaries)).

## 9. Two-week learning plan (1–2 hours a day)

| Day | Read / do | Explain out loud afterwards |
|---|---|---|
| 1 | run it, the Help page scenarios, [ARCHITECTURE.md](ARCHITECTURE.md) | What happens from "click seat" to "e-ticket"? Which services are involved? |
| 2 | `backend/pom.xml`, `contracts/`, `gateway/default.conf.template`, [MICROSERVICES.md](MICROSERVICES.md) | Why these six services? How does a URL find its service? Why no Eureka? |
| 3 | `common/error`, `common/security`, `identity-service` | How is a JWT created, sent, verified by EVERY service? Service tokens? |
| 4 | `catalog/entity` + `MovieSpecifications` + `CatalogBrowseService` | N+1 problem and JOIN FETCH; Specification pattern; cache-aside |
| 5 | `booking/entity` (Booking, BookingStatus, ShowSeat) + `booking/rules` | Aggregate root, state machine, why no setters |
| 6 | `ShowSeatRepository.claim`, run `scripts/smoke-test.sh` | 3 ways to prevent double booking and their trade-offs |
| 7 | Pricing package + `PricingEngineTest` | Strategy vs Chain of Responsibility; add a weekend surcharge rule |
| 8 | `common/event/*`, outbox tables in Postgres | Dual-write problem, outbox, at-least-once, idempotent consumer |
| 9 | `PaymentService`, `RefundListener` | Saga, compensation, why no remote call inside a transaction |
| 10 | [KAFKA.md](KAFKA.md), Kafka UI, the 3 experiments there | Topics per service, keys and ordering, consumer groups |
| 11 | `assistant/rag/*`, `PolicyRetrievalTest` | RAG pipeline, embeddings, chunking, evaluation |
| 12 | `BookKaroTools`, `AssistantService`, MCP curl calls | Tool calling loop, memory, guardrails, fallback |
| 13 | Frontend + [REACT_FOR_BACKEND_ENGINEERS.md](REACT_FOR_BACKEND_ENGINEERS.md) | Server vs client state, memo/useCallback on the seat map, HOCs |
| 14 | [FILES_EXPLAINED.md](FILES_EXPLAINED.md), [PRODUCTION_DEPLOY.md](PRODUCTION_DEPLOY.md), [MONOLITH_TO_MICROSERVICES.md](MONOLITH_TO_MICROSERVICES.md) | How does a push reach the live site? Tell the migration story; do the 2-minute pitch |

### Hands-on exercises (each one touches a real pattern)

1. **Weekend surcharge** — new `PricingRule` adding ₹20/ticket on Sat/Sun. Unit-test it. *(Open/Closed)*
2. **Movie reviews - a 7th microservice** — copy `notification-service` as a template → `review-service` (port 8087,
   `review_db`). Only users with a CONFIRMED booking may review → subscribe to `booking-events`. Add it to the pom,
   `docker-compose.yml`, the gateway table and `deploy/kubernetes/base`. *(new service + events)*
3. **Max 2 active holds per user** — enforce in `BookingService.hold`. Where should the rule live and why?
4. **Wishlist / "notify me"** — when `ShowScheduled` arrives for a movie a user wished for, notify them.
5. **Redis seat-lock variant** — `SET seat:{showId}:{seatId} {bookingId} NX PX 480000` behind a `SeatLockPort`; compare with SQL.
6. **Testcontainers** — integration test that starts Postgres, runs Flyway, and fires 50 concurrent holds.
7. **Assistant tool** — `topRatedMovies(city)`; then a RAG eval that checks the final answer text.
8. **Contract test** — Pact between payment-service (consumer) and booking-service (provider) for `/internal/v1/bookings/{id}/payable`.
9. **Gateway filter** — add a filter to `gateway-service` that rejects requests without a `User-Agent`, with a unit test like `GatewayFiltersTest`.
10. **Dead-letter topic** — `DefaultErrorHandler` with backoff + `DeadLetterPublishingRecoverer` in `common`, with a test.

## 10. Interview ready

- [INTERVIEW_GUIDE.md](INTERVIEW_GUIDE.md) - your 2-minute pitch, Q&A per topic, "design BookMyShow", STAR stories
- [DECISIONS.md](DECISIONS.md) - why every big choice was made, with the trade-off (ADRs)
- [MICROSERVICES.md](MICROSERVICES.md), [KAFKA.md](KAFKA.md), [DESIGN_PATTERNS.md](DESIGN_PATTERNS.md) - the building blocks

## 11. Glossary

| Word | Meaning here |
|---|---|
| **Service** | one Spring Boot app with one business capability and its own database (e.g. booking-service) |
| **API gateway** | the single front door (Spring Cloud Gateway) that routes `/api/v1/<area>` to the owning service, checks tokens and limits request rates |
| **Service discovery** | finding another service by name (`http://booking-service:8083`) - DNS from Docker/Kubernetes |
| **Event** | a fact in the past ("PaymentSucceeded") published to Kafka for anyone interested |
| **Topic / partition / consumer group** | Kafka's named log / its parallel slices / a set of instances sharing the work - [KAFKA.md](KAFKA.md) |
| **Outbox** | events are saved in the same DB transaction as the data, then sent - never lost |
| **Saga** | a business flow across services as a chain of local transactions + compensations |
| **Idempotent** | doing it twice has the same effect as once (needed because messages can repeat) |
| **Hold** | seats reserved for 8 minutes while you pay |
| **Projection** | a local copy of another service's data, built from its events (booking's `show_seat`) |
| **JWT** | signed token proving who you are; every service can verify it alone |
| **RAG** | the AI answers from our policy documents, found by search, instead of guessing |
| **MCP** | a standard protocol so external AI apps (Claude Desktop, IDEs) can use BookKaro's tools |
| **Testcontainers** | real Postgres in Docker during tests |
| **Kustomize overlay** | the base Kubernetes YAML + only what differs for one environment |
| **GHCR** | GitHub Container Registry - where CI publishes our Docker images |
