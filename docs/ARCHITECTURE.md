# Architecture

## 1. The big picture

BookKaro is a **modular monolith**: ONE deployable Spring Boot application, internally split into
modules that behave like future microservices.

```mermaid
flowchart LR
    UI[React SPA] -->|/api/v1 + JWT| APP
    subgraph APP[bookkaro-app  - one JVM]
        direction LR
        ID[identity]
        CAT[catalog]
        BK[booking]
        PAY[payment]
        NOTI[notification]
        AI[assistant]
        COMMON[(shared kernel:<br/>security, outbox,<br/>idempotency, errors)]
    end
    CAT -. ShowScheduled events .-> BK
    PAY -- BookingQueries --> BK
    AI -- CatalogQueries / BookingQueries --> CAT & BK
    NOTI -- UserDirectory --> ID
    APP --> PG[(PostgreSQL<br/>one schema per module<br/>+ pgvector)]
    APP --> REDIS[(Redis cache)]
    APP <--> KAFKA[[Kafka: bookkaro.events.v1]]
    AI --> LLM[Ollama / OpenAI]
```

**Why not microservices from day one?** Microservices add network failures, distributed
transactions, deployments and monitoring for every service. A modular monolith gives you the same
*design* discipline (boundaries, owned data, events) with the *operational* simplicity of one app.
When one module really needs to scale or deploy independently, you extract it
(see [MICROSERVICES_MIGRATION.md](MICROSERVICES_MIGRATION.md)).

## 2. Modules and their contracts

Each module = `<name>-api` (public contract) + `<name>-core` (private implementation).
A `-core` can depend on other modules' **`-api` only**. Maven enforces this at compile time;
`ArchitectureTest` (ArchUnit) enforces the finer rules.

| Module | Owns (schema) | Public API (port) | Publishes events | Listens to |
|---|---|---|---|---|
| identity | `identity` users | `UserDirectory` | `UserRegistered` | – |
| catalog | `catalog` cities, venues, screens, seats, movies, shows | `CatalogQueries` | `ShowScheduled`, `ShowCancelled` | – |
| booking | `booking` show_seat, booking, coupon, show_info | `BookingQueries` | `BookingConfirmed`, `BookingCancelled`, `BookingExpired`, `BookingConfirmationFailed` | `ShowScheduled`, `ShowCancelled`, `PaymentSucceeded`, `PaymentFailed` |
| payment | `payment` payment | – | `PaymentSucceeded`, `PaymentFailed`, `PaymentRefunded` | `BookingCancelled`, `BookingConfirmationFailed` |
| notification | `notification` notification | – | – | user, booking and payment events |
| assistant | `assistant` policy_chunk (vectors) | – | – | – (reads via catalog/booking APIs) |
| *shared kernel* | `platform` outbox, processed_event, idempotency | `EventPublisher`, `IdempotencyService`, `JwtTokenService` | | |

### Data ownership rules (the most important rule for a future split)

1. A module reads and writes **only its own schema**.
2. **No foreign keys across schemas.** `booking.show_seat.show_id` is just a number.
3. Need another module's data? Either ask its `-api` port (synchronous) or keep your **own copy**
   fed by its events (asynchronous). Booking keeps `show_info` + `show_seat` built from `ShowScheduled`.
4. Flyway scripts live inside each module (`db/migration/<module>/`) with their own version range
   (platform 1.x, identity 10.x, catalog 20.x, booking 30.x, payment 40.x, notification 50.x).

## 3. Synchronous vs asynchronous communication

| Use | When | Example |
|---|---|---|
| **Query port** (sync, in-process call today / HTTP tomorrow) | you need an answer *now* to continue | payment asks booking "how much should I charge?" (`BookingQueries.findPayable`) |
| **Integration event** (async, at-least-once) | something *happened*; others may react, you don't wait | `PaymentSucceeded` → booking confirms → `BookingConfirmed` → notification sends ticket |

## 4. How an event travels (transactional outbox)

```mermaid
sequenceDiagram
    participant S as PaymentService
    participant DB as Postgres
    participant R as OutboxRelay (every 500ms)
    participant T as EventTransport
    participant L as @EventListener (booking)
    S->>DB: BEGIN; update payment=SUCCEEDED; insert outbox_event; COMMIT
    R->>DB: select due PENDING rows (FOR UPDATE SKIP LOCKED)
    R->>T: send(event)
    alt transport = in-process
        T->>L: ApplicationEventPublisher.publishEvent
    else transport = kafka
        T->>T: KafkaTemplate.send(topic, key, json) -> broker
        Note over T,L: KafkaEventBridge consumes and re-publishes locally
    end
    L->>DB: processed_event insert (dedupe) + business change
    R->>DB: mark PUBLISHED (or retry with backoff, DEAD after 8 tries)
```

Guarantees: an event is stored **if and only if** the business change committed, and it is
delivered **at least once**. Every listener is therefore **idempotent** (`ProcessedEventStore`).

## 5. The booking saga (the heart of the system)

```mermaid
sequenceDiagram
    actor U as Customer
    participant B as booking
    participant P as payment
    participant N as notification
    U->>B: POST /bookings (seats, Idempotency-Key)
    B->>B: atomic UPDATE seats AVAILABLE->HELD (8 min)
    B-->>U: 201 PENDING_PAYMENT + bill
    U->>P: POST /payments (UPI / card)
    P->>B: BookingQueries.findPayable (sync)
    P->>P: TX1 insert INITIATED · call gateway (no TX!) · TX2 SUCCEEDED + outbox
    Note over U,P: with Razorpay/Stripe the result arrives later via signed callback, webhook or reconciliation (PAYMENTS.md)
    P-->>U: 201 SUCCEEDED
    P--)B: PaymentSucceeded
    alt seats still held
        B->>B: HELD->BOOKED, booking CONFIRMED
        B--)N: BookingConfirmed -> e-ticket (email/SMS/in-app)
    else hold expired meanwhile
        B--)P: BookingConfirmationFailed
        P->>P: refund (compensation)
        P--)N: PaymentRefunded
    end
    U->>U: UI polls GET /bookings/{id} until CONFIRMED
```

### Preventing double booking

`ShowSeatRepository.claim(...)` is one SQL statement:

```sql
UPDATE show_seat SET status='HELD', booking_id=?, hold_expires_at=?
WHERE show_id=? AND id IN (?) AND (status='AVAILABLE' OR (status='HELD' AND hold_expires_at < now))
```

The row lock taken by `UPDATE` serialises competing requests; we compare "rows updated" with
"seats requested" and roll back on mismatch. No distributed lock, no retries — and the smoke test
proves 20 parallel requests for one seat produce exactly one winner.

## 6. Cross-cutting concerns

| Concern | Where | Notes |
|---|---|---|
| Authentication | `JwtAuthenticationFilter`, `JwtTokenService` | stateless HS256 JWT; every module can verify it |
| Authorization | `SecurityConfig` + `PublicEndpoints` per module | `/api/v1/admin/**` = ADMIN; ownership checks in services (404 for other users' bookings) |
| Errors | `GlobalExceptionHandler` | RFC 9457 Problem Details with a stable `code` and `traceId` |
| Validation | Bean Validation on request records | field errors returned as `errors: {field: message}` |
| Idempotency | `IdempotencyService` | `Idempotency-Key` header on create-booking and pay |
| Caching | `CacheConfig` + `@Cacheable` | Redis in Docker, in-memory locally; seat maps are never cached |
| Resilience | Resilience4j circuit breakers | payment gateways and the LLM |
| Observability | `CorrelationIdFilter`, Micrometer, OpenTelemetry | request + trace id in every log line, business metrics, traces to Grafana — see [OBSERVABILITY.md](OBSERVABILITY.md) |
| Rate limiting | `RateLimiter` (in-memory or Redis) | login brute-force protection, AI endpoints |
| Multiple instances | `ClusterLock` (Postgres advisory lock), outbox `SKIP LOCKED`, Redis, chat memory in Postgres | safe to run N replicas behind a load balancer |
| Time | `Clock` bean | business code never calls `Instant.now()` directly → testable |
| Schema | Flyway, `ddl-auto=validate` | Hibernate checks entities match the migrations at startup |

## 7. Frontend architecture

```
src/
├── app/            router (lazy-loaded admin), layout
├── shared/         api client (axios + interceptors), query client & keys, UI kit, hooks, formatters
└── features/       one folder per business feature: auth, city, movies, shows, booking, payment,
                    assistant, notifications, search, admin  (mirrors the backend modules)
```

- **Server state** (movies, seats, bookings) lives in **TanStack Query** — cached, deduplicated, auto-refetched.
- **Client state** (signed-in user, selected city) lives in small React contexts.
- **Business logic** that is not UI (seat selection rules) is a **pure reducer** with unit tests.
- One **axios instance** adds the JWT and converts errors into `ApiError { status, code, message }`.
