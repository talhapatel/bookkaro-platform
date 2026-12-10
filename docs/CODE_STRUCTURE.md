# Code structure — where is what?

Six Spring Boot services that all look the same inside. Learn one, and you know them all.

## 1. The whole repository

```
bookkaro-platform/
├── run.sh                    one command: start everything in Docker (./run.sh --help)
├── docker-compose.yml        everything: gateway, frontend, 6 services, Postgres, Redis, Kafka, Grafana, Kafka UI
├── compose.ollama.yml        optional local AI (Ollama) instead of Groq: ./run.sh --ollama
├── gateway/                  API gateway: nginx routing table (default.conf.template) + Dockerfile
├── infra/postgres/           create-databases.sql: one database per service
├── deploy/k3s/               public server: bootstrap.sh (k3s + Argo CD), OpenBao setup and helpers
├── gitops/                   Argo CD apps: OpenBao, External Secrets, the app (k8s/overlays/oracle)
├── backend/                  Java 21 / Spring Boot 4 - a Maven multi-module build
│   ├── pom.xml               parent: the module list + shared versions
│   ├── Dockerfile            ONE Dockerfile for every service (--build-arg SERVICE=booking-service)
│   ├── common/               library: security (JWT), errors, outbox + Kafka, idempotency, ServiceClient, metrics,
│   │                         bookkaro-common.yml (shared settings), platform DB tables
│   ├── contracts/            library: events + HTTP clients = what services say to each other
│   │   └── src/main/java/com/hungrycoders/bookkaro/contracts/
│   │       ├── identity/     UserRegistered, UserDirectory, IdentityClient
│   │       ├── catalog/      ShowScheduled, ShowCancelled, SeatCategory, CatalogQueries, CatalogClient
│   │       ├── booking/      BookingConfirmed/Cancelled/Expired/ConfirmationFailed, BookingQueries/Commands, BookingClient
│   │       └── payment/      PaymentSucceeded/Failed/Refunded, PaymentMethod, PaymentCommands, PaymentClient
│   └── services/
│       ├── identity-service/       :8081  users, register, login (issues JWTs)
│       ├── catalog-service/        :8082  cities, cinemas, screens, movies, shows (+ demo catalog)
│       ├── booking-service/        :8083  seat inventory, holds, pricing, bookings, refunds  ← the heart
│       ├── payment-service/        :8084  payments, gateways (sandbox, Razorpay, Stripe), webhooks
│       ├── notification-service/   :8085  email / SMS / in-app messages (reacts to events only)
│       └── assistant-service/      :8086  Gen AI: chat agent, RAG, tools, MCP server
├── frontend/                 React 19 + Vite: app/ (routes, layout), features/<area>/, shared/ (api, components, hooks, hoc)
├── k8s/                      Kubernetes (Kustomize): base (services/, app/, data/) + overlays local / local-ai / ghcr + optional/
├── scripts/                  smoke-test.sh (end-to-end through the gateway), k8s-up.sh, k8s-down.sh
├── .github/                  CI/CD pipeline (workflows/ci.yml) + Dependabot
└── docs/                     ← you are here
```

## 2. Inside one service (same everywhere)

```
services/booking-service/
├── pom.xml                       depends on: contracts (which brings common)
└── src/
    ├── main/java/com/hungrycoders/bookkaro/
    │   ├── BookingServiceApplication.java   main class - run it in IntelliJ
    │   └── booking/
    │       ├── controller/   REST endpoints: public /api/v1/** + Internal*Controller for /internal/v1/**
    │       ├── service/      use cases: one @Transactional method = one action   ← read this first
    │       ├── repository/   Spring Data JPA interfaces                         database access
    │       ├── entity/       JPA entities + enums (+ their small rules)          the data
    │       ├── dto/          response records returned by the API                never return an entity
    │       ├── event/        Kafka listeners: reactions to OTHER services' events
    │       ├── scheduler/    @Scheduled background jobs
    │       ├── rules/        pure business rules (pricing, refunds, best seats) - no Spring, easy to test
    │       ├── config/       Spring config: public endpoints, ClientsConfig (who this service calls)
    │       └── demo/         demo data THIS service owns (seeded on start)
    ├── main/resources/
    │   ├── application.yml               name, port, database, Kafka topics (+ imports bookkaro-common.yml)
    │   └── db/migration/booking/V*.sql   Flyway: this service's own schema
    └── test/java/com/hungrycoders/bookkaro/
        ├── booking/...                   unit tests next to the code + ArchitectureTest (layers)
        └── it/                           integration tests: IntegrationTest base, fixtures, fakes for neighbours
```

Not every service needs every folder: notification has `channel/` (email, SMS, in-app), payment has `gateway/`
(one class per provider), assistant has `rag/`, `tools/`, `mcp/`.

### The layers (top calls down, never up)

```
controller  →  service  →  repository  →  entity
                  │  ↘ rules (pure Java)
                  ├─ EventPublisher (outbox → Kafka)      "tell"
                  └─ contracts client (BookingClient...)  "ask"   ← only in payment, notification, assistant
```
`ArchitectureTest` in each service fails the build if, e.g., a controller uses a repository.

## 3. The rule between services

**A service never imports another service's code** - Maven makes it impossible (no dependency). It may use only:
1. the **events** of another service (from `contracts`) - received from Kafka by its `event/` listeners,
2. the **client** of another service (from `contracts`) - declared in its `config/ClientsConfig`.

| Service | Calls over HTTP (ask) | Listens to (tell) | Publishes |
|---|---|---|---|
| identity | - | - | identity-events |
| catalog | - | - | catalog-events |
| booking | - | catalog-events, payment-events | booking-events |
| payment | booking (`findPayable`) | booking-events | payment-events |
| notification | identity (email address) | identity, booking, payment events | - |
| assistant | catalog, booking, payment | - | - |

## 4. Follow one request through the code: "Pay for my booking"

1. Browser → `POST /api/v1/payments` → **gateway** (`gateway/default.conf.template`: `/api/v1/payments` → payment-service).
2. `payment/controller/PaymentController.pay` - JWT already verified by `common/security/JwtAuthenticationFilter`.
3. `payment/service/PaymentService.pay` → asks booking-service via `BookingClient.findPayable`
   (HTTP `GET /internal/v1/bookings/{id}/payable`, service token, timeout, circuit breaker).
4. Charges through `payment/gateway/*` (sandbox card / UPI / Razorpay / Stripe) **outside** any DB transaction.
5. Saves the result + `PaymentSucceeded` into the outbox in ONE transaction.
6. `common/event/outbox/OutboxRelay` → `KafkaEventTransport` → topic `payment-events`.
7. booking-service: `KafkaEventBridge` → `booking/event/PaymentEventsListener` → `BookingService.confirmPaid` →
   seats BOOKED → `BookingConfirmed` → topic `booking-events`.
8. notification-service: `notification/event/NotificationEventHandlers` → e-ticket in the inbox (the 🔔 bell).

## 5. Where is ...?

| I want to change... | Go to |
|---|---|
| which URL goes to which service | `gateway/default.conf.template` (and `k8s/optional/gateway-api.yaml`, `frontend/vite.config.js`) |
| a setting for all services | `backend/common/src/main/resources/bookkaro-common.yml` |
| one service's settings | `backend/services/<name>-service/src/main/resources/application.yml` |
| seat price rules | `booking-service/.../booking/rules/pricing/` |
| refund rules | `booking-service/.../booking/rules/refund/TieredRefundPolicy` |
| an event's fields | `backend/contracts/.../contracts/<publisher>/` (add fields only!) |
| what the AI can do | `assistant-service/.../assistant/tools/BookKaroTools` |
| the AI's knowledge | `assistant-service/src/main/resources/assistant/policies/*.md` or Admin → AI & RAG |
| demo data | `catalog/demo/DemoCatalogSeeder`, `identity/demo/DemoUsersSeeder`, `booking/demo/DemoOffersSeeder` |
| a table | a NEW `V<n>__*.sql` in that service's `db/migration/<service>/` (never edit an applied one) |
| a screen | `frontend/src/features/<area>/` |

## 6. Naming conventions

| Thing | Name | Example |
|---|---|---|
| service folder / jar / image | `<capability>-service` | `booking-service`, `bookkaro-booking-service:local` |
| database | `<capability>_db` | `booking_db` |
| Kafka topic | `<publisher>-events` | `booking-events` |
| public API | `/api/v1/<area>` | `/api/v1/bookings` |
| internal API | `/internal/v1/<area>` | `/internal/v1/bookings/{id}/payable` |
| event | past tense fact | `PaymentSucceeded`, not `ConfirmBooking` |
| use case method | verb | `hold`, `confirmPaid`, `cancel` |
| unit test / integration test | `*Test` / `*IT` | `PricingEngineTest`, `BookingFlowIT` |
