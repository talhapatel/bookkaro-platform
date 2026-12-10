# Start here 👋

BookKaro is a BookMyShow-style movie ticketing platform built to **learn full-stack engineering end to end**:
Java/Spring Boot microservices, Kafka, Postgres, React, Gen AI (Spring AI), Docker, Kubernetes and CI/CD -
with every decision explained. This page gets you from zero to "I understand it and can explain it" in order.

## 1. What you need

| Tool | Why | Check |
|---|---|---|
| Docker Desktop (give it **6 GB RAM**, 10 GB with local AI) | runs everything | `docker info` |
| Git | get the code | `git --version` |
| *(optional)* Java 21 + IntelliJ | run/debug services yourself | `java -version` |
| *(optional)* Node 22 | run the React app in dev mode | `node -v` |

## 2. Run it (3 steps)

```bash
git clone https://github.com/talhapatel/bookkaro-platform.git
cd bookkaro-platform
./run.sh                 # first time 8-20 min (downloads + builds), then ~1-2 min
```

Open **http://localhost:3000** and sign in with `demo@bookkaro.dev` / `Demo@1234` (admin: `admin@bookkaro.dev` / `Admin@1234`).

AI assistant: put a free Groq key in `.env` (`GROQ_API_KEY=gsk_...`, https://console.groq.com/keys), or run
`./run.sh --ollama` for a small model on your own computer. Grafana (http://localhost:3001) and
Kafka UI (http://localhost:8090) are always on. Want the public demo, run like production?
[PRODUCTION_DEPLOY_SIMPLE.md](PRODUCTION_DEPLOY_SIMPLE.md). More: [RUNNING_LOCALLY.md](RUNNING_LOCALLY.md).

What just started (`./run.sh status`):

```
gateway (nginx :3000) ─► frontend + identity, catalog, booking, payment, notification, assistant services
                          Postgres (6 databases) · Kafka · Redis
```

## 3. Your first hour

1. **Play** (15 min) - click the **?** in the header. Do scenarios 1-5: book a ticket, pay with the declined card then
   UPI, race for a seat, cancel for a refund. Each scenario says which system design concept you just saw.
2. **See the architecture** (15 min) - read [ARCHITECTURE.md](ARCHITECTURE.md) sections 1-2: the six services and why they are cut that way.
3. **Watch the events** (10 min) - open Kafka UI at http://localhost:8090 (started by `./run.sh`), book and
   pay again, and watch `payment-events` → `booking-events` (that is the saga!).
4. **Follow one request in the code** (20 min) - [CODE_STRUCTURE.md §4](CODE_STRUCTURE.md#4-follow-one-request-through-the-code-pay-for-my-booking)
   "Pay for my booking": open each file it names.

## 4. How to read the code (in this order)

| # | Read | You learn |
|---|---|---|
| 1 | `backend/services/identity-service` | the smallest service: controller → service → repository → entity, JWT |
| 2 | `backend/services/catalog-service` | a normal CRUD + read-heavy service: caching, admin APIs, publishing events |
| 3 | `backend/services/booking-service` | the hard one: concurrency, holds, pricing rules, saga, projections |
| 4 | `backend/services/payment-service` | external providers, webhooks, an HTTP call to another service, compensation |
| 5 | `backend/services/notification-service` | a pure event consumer |
| 6 | `backend/common` | what every service gets for free: security, outbox, Kafka, ServiceClient |
| 7 | `backend/contracts` | the language between services |
| 8 | `gateway/default.conf.template` | how one URL finds its service |
| 9 | `backend/services/assistant-service` | Gen AI: tools, RAG, MCP, human-in-the-loop ([GEN_AI.md](GEN_AI.md)) |
| 10 | `frontend/src` | React, explained for backend devs ([REACT_FOR_BACKEND_ENGINEERS.md](REACT_FOR_BACKEND_ENGINEERS.md)) |
| 11 | `k8s/`, `.github/workflows/ci.yml` | deployment and CI/CD ([KUBERNETES.md](KUBERNETES.md), [CI_CD.md](CI_CD.md)) |

Every service has the same folders, so after #1 the others are quick ([CODE_STRUCTURE.md](CODE_STRUCTURE.md)).

## 5. Run the tests

```bash
cd backend
./mvnw test                                        # unit + architecture tests (no Docker needed), all services
./mvnw verify                                      # + integration tests with a real Postgres (needs Docker)
./mvnw -pl services/booking-service -am verify     # just one service (and the libraries it uses)
cd ../frontend && npm ci && npm test && npm run lint
cd .. && scripts/smoke-test.sh                      # end-to-end against the running system (./run.sh first)
```

## 6. Run a service from IntelliJ (debugging)

1. Open the `backend` folder in IntelliJ as a Maven project (it finds all modules).
2. Start only the infrastructure in Docker:
   `docker compose up -d postgres db-init redis kafka`
3. Run e.g. `BookingServiceApplication` with environment variables
   `DB_PORT=15432;REDIS_PORT=16379;KAFKA_BOOTSTRAP=localhost:19094`. Start the other services the same way
   (each has its own `...ServiceApplication` and port 8081-8086).
4. Frontend: `cd frontend && npm install && VITE_DIRECT=true npm run dev` → http://localhost:5173
   (Vite sends each `/api/v1/...` prefix straight to the right port - the gateway's table, see `vite.config.js`).

## 7. Your first change (exercise)

Add a coupon `STUDENT25` (25% off, max Rs 120):
1. `booking-service/.../booking/demo/DemoOffersSeeder.java` - copy the `FIRST50` line and change it.
2. `./run.sh` again (rebuilds the changed service), go to seat selection, apply `STUDENT25`.
3. Bonus: write a test in `PricingEngineTest` for it. Bonus 2: explain why the coupon lives in booking-service and
   not in payment-service (hint: [ARCHITECTURE.md §2](ARCHITECTURE.md#2-why-these-six-services-business-boundaries)).

More exercises: [LEARNING_PATH.md](LEARNING_PATH.md).

## 8. Interview ready

- [INTERVIEW_GUIDE.md](INTERVIEW_GUIDE.md) - your 2-minute pitch, Q&A per topic, "design BookMyShow", STAR stories
- [DECISIONS.md](DECISIONS.md) - why every big choice was made, with the trade-off (ADRs)
- [MICROSERVICES.md](MICROSERVICES.md), [KAFKA.md](KAFKA.md), [DESIGN_PATTERNS.md](DESIGN_PATTERNS.md) - the building blocks

## 9. Glossary

| Word | Meaning here |
|---|---|
| **Service** | one Spring Boot app with one business capability and its own database (e.g. booking-service) |
| **API gateway** | the single front door (nginx) that routes `/api/v1/<area>` to the owning service |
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
