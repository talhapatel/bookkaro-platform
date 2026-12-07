# Design Patterns in BookKaro — explained simply

Every pattern below is **really used** in the code. For each one: *what it is* in one or two
sentences, *where* to look, and *why* we needed it. Open the file next to this page and read them together.

> Tip for interviews: never just name a pattern. Say **the problem**, **the pattern**, and **the trade-off**.

---

## A. Architecture-level patterns

| Pattern | In simple words | Where | Why here |
|---|---|---|---|
| **Modular monolith** | One app, but split into modules with walls between them. | `backend/modules/*` | Clean boundaries without microservice ops cost. |
| **Ports & Adapters (Hexagonal)** | Business code talks to interfaces ("ports"); technology plugs in behind them ("adapters"). | `CatalogQueries`, `BookingQueries`, `UserDirectory`, `PaymentGateway`, `EventPublisher` | Swap in-process call ↔ HTTP client, mock gateway ↔ Razorpay, Spring events ↔ Kafka without touching business code. |
| **Shared kernel** | A *small* library of technical code everyone shares. | `shared/bookkaro-common` | Security, errors, outbox written once. Rule: no business logic inside. |
| **Database per module (schema per module)** | Each module owns its tables; others can't touch them. | `db/migration/<module>/` | The #1 thing that makes a later microservice split possible. |
| **Layered module** | controller → service → repository → entity, dependencies point inwards. | every `*-core` | Business rules don't depend on HTTP; checked by `ArchitectureTest`. |
| **Composition root** | One place that assembles all the parts. | `app/bookkaro-app` | Modules don't know each other's implementations. |

## B. Domain-Driven Design building blocks

| Pattern | In simple words | Where |
|---|---|---|
| **Aggregate root** | The "boss" object you go through to change a group of objects. | `Booking` (with its seats), `Screen` (creates its `Seat`s) |
| **Rich domain model** | Rules live *inside* entities (`booking.confirm()`), not in setters called from services. | `Booking`, `Show.schedule()`, `Payment.succeeded()` |
| **Value object** | A small immutable thing defined by its values, not an id. | `BookedSeat`, `PriceBreakdown`, `RefundQuote` |
| **State machine** | Allowed status changes are listed explicitly; illegal jumps throw. | `BookingStatus.canMoveTo` |
| **Factory method** | A named static method that builds a *valid* object. | `Show.schedule(...)`, `Booking.hold(...)`, `DiscountStrategy.of(coupon)` |
| **Repository** | A collection-like interface for loading/saving aggregates. | all `*Repository` (Spring Data JPA) |
| **Layer supertype** | Common fields in one base class. | `BaseEntity` (id, createdAt, updatedAt) |
| **Domain events / integration events** | "Something happened" messages other modules react to. | `*-api/.../BookingConfirmed.java` etc. |

## C. Classic Gang-of-Four patterns

### Strategy — "same job, interchangeable ways"
*Analogy: you can pay by card or UPI; the shop doesn't care which.*

| Strategy interface | Implementations | Chosen by |
|---|---|---|
| `DiscountStrategy` (sealed) | `Percentage`, `Flat` | coupon type |
| `RefundPolicy` | `TieredRefundPolicy` | Spring bean (swap for a festival policy) |
| `PaymentGateway` | `MockCardGateway`, `MockUpiGateway` | payment method |
| `NotificationChannel` | `EmailChannel`, `SmsChannel`, `InAppChannel` | all of them, fan-out |
| `EventTransport` | `InProcessEventTransport`, `KafkaEventTransport` | `bookkaro.events.transport` |
| `PolicyKnowledgeBase` | `KeywordKnowledgeBase`, `PgVectorKnowledgeBase` | is an embedding model configured? |

### Chain of Responsibility / Pipeline — "pass the work along a line of steps"
- `PricingEngine` runs `SeatPriceRule` → `ConvenienceFeeRule` → `CouponDiscountRule` (ordered with `@Order`).
  Adding a *weekend surcharge* = one new `PricingRule` class. (**Open/Closed principle**)
- Spring Security itself is a filter chain; `JwtAuthenticationFilter` is one link.

### Builder — "build a complex object step by step"
- `ScreenLayoutBuilder.forVenue(...).rows(CLASSIC, A..D, 14, aisles).rows(RECLINER, J, 8).build()`
  creates 120 correctly numbered seats with aisle gaps and validates at the end.

### Adapter — "make one interface look like another"
- `KafkaEventBridge` turns a Kafka record into a normal Spring event, so listeners don't know Kafka exists.
- Mock gateways adapt "provider APIs" to our `PaymentGateway` port.

### Decorator — "wrap an object to add behaviour"
- `PaymentGatewayRouter` wraps every gateway call in a **circuit breaker** without changing the gateways.

### Proxy — "a stand-in that controls access to the real thing"
- `UpgradingKnowledgeBase` starts with keyword search and silently switches to vector search once the
  embedding model is ready. Callers never notice.

### Facade — "one simple door into a complex room"
- `CatalogQueries` hides repositories, joins and entities behind 4 methods returning snapshots.

### Observer / Publish–Subscribe
- Modules subscribe with `@EventListener`; the publisher doesn't know who listens.
  The notification module is *only* subscribers.

### Template-ish fan-out / Specification
- **Specification** (`MovieSpecifications`): each search filter is a small object; only the filters the
  user sent are AND-ed together. No string-concatenated SQL.

## D. Distributed-systems & reliability patterns (the interview favourites)

| Pattern | Problem it solves | Where |
|---|---|---|
| **Transactional Outbox** | "Saved the booking but crashed before sending the event" (dual write). Event is stored in the *same* DB transaction. | `OutboxEventPublisher`, `OutboxRelay` |
| **Polling publisher + retry + dead letter** | Delivering outbox rows with backoff; give up after N tries and keep the row for inspection. | `OutboxRelay`, `OutboxMessage.markFailed` |
| **Idempotent consumer** | At-least-once delivery means duplicates; process each event once per consumer. | `ProcessedEventStore.firstTime(...)` |
| **Idempotency key** | Client retries must not create two bookings or charge twice. | `IdempotencyService`, `Idempotency-Key` header |
| **Saga (choreography)** | A business transaction across modules without a distributed DB transaction. | hold → pay → confirm, see ARCHITECTURE §5 |
| **Compensating transaction** | Undo a completed step when a later one fails (refund). | `BookingConfirmationFailed` → `RefundListener` |
| **Event-carried state transfer** | Send all needed data in the event so the receiver needs no callback. | `ShowScheduled` carries every seat + price |
| **Local read model (CQRS-lite)** | Keep your own copy of other modules' data, optimised for your reads. | `booking.show_info`, `ShowSeat` |
| **Atomic conditional update (compare-and-set)** | Two users click the same seat at the same millisecond. | `ShowSeatRepository.claim` |
| **Optimistic locking** | Detect lost updates without locking rows. | `@Version` on `Booking`, `Movie`, `Payment` |
| **Pessimistic lock + SKIP LOCKED** | Several app instances relaying the outbox must not take the same row. | `OutboxRepository.lockPending` |
| **Distributed lock (leader for a job)** | 3 replicas = every `@Scheduled` job runs 3 times. | `ClusterLock` (Postgres advisory lock; ShedLock is the library version) |
| **Shared-state rate limiting** | Per-instance counters are useless behind a load balancer. | `RedisRateLimiter` (INCR + EXPIRE, fails open) |
| **Circuit breaker** | Stop calling a dead dependency; fail fast. | Resilience4j: payment gateways, LLM |
| **Timeout** | Never wait forever on a remote call. | LLM call with `Future.get(timeout)`, Kafka send `get(5s)` |
| **Rate limiting** | Protect expensive endpoints (LLM) from abuse. | `RateLimiter` in the assistant |
| **Graceful degradation / fallback** | Keep working when a dependency is down. | assistant "basic mode", keyword RAG |
| **Cache-aside** | Read-heavy catalog data from Redis, evict on writes. | `@Cacheable`/`@CacheEvict` in catalog services |
| **No remote call inside a DB transaction** | Holding locks/connections while waiting for a gateway. | `PaymentService.pay` (TX1 → call → TX2) |
| **Correlation id** | Find all logs of one request. | `CorrelationIdFilter` (`X-Request-Id`) |
| **Webhook with HMAC signature verification** | Anyone can POST to a public URL; prove it came from the provider. | `PaymentWebhookController`, `Signatures` |
| **Reconciliation** | Callbacks and webhooks get lost; periodically ask the source of truth. | `PaymentReconciliationJob` |
| **Hosted checkout (redirect / popup)** | Never handle card data yourself (PCI scope). | `RazorpayGateway`, `StripeGateway` |

## E. API design patterns

- **DTOs / request–response records** — entities are never serialised; `controller/*Controller` request records and `dto/*` views are the contract.
- **Problem Details (RFC 9457)** — one error shape with a machine-readable `code`.
- **API versioning in the URL** — `/api/v1/...`.
- **Pagination envelope** — `PageResponse<T>` instead of leaking Spring's `Page` JSON.
- **Hypermedia-lite "next step" fields** — e.g. `holdExpiresAt` tells the client how long it has.

## F. Gen AI patterns (see GEN_AI.md for details)

| Pattern | Where |
|---|---|
| **RAG** (retrieve → augment → generate) | `AssistantService`, `rag/*` |
| **Tool / function calling** | `BookKaroTools` (`@Tool`) |
| **Structured output** | `SmartSearchService` → `.entity(SearchCriteria.class)` |
| **Conversation memory window** | `MessageWindowChatMemory` (last 12 messages per user+conversation) |
| **Human in the loop (two-step commit)** | AI tools only PREPARE (hold seats, quote a refund) and save a pending action; the customer's Confirm click runs it (`ActionService`). |
| **Guardrails** | input length, rate limit, system-prompt rules, prompt-injection notice, timeouts |
| **Model Context Protocol (MCP)** | same tools exposed at `/api/v1/mcp` for any MCP client |

## G. Frontend patterns

| Pattern | Where |
|---|---|
| **Feature folders** (mirror backend modules) | `frontend/src/features/*` |
| **Server-state cache** | TanStack Query hooks in `features/*/api.js` |
| **Provider pattern** | `AuthProvider`, `CityProvider`, `ToastProvider` |
| **Reducer for business rules** (pure + tested) | `seatSelection.js` |
| **Custom hooks** | `useCountdown`, `useLocalStorage`, `useSeatMap` |
| **Route guards** | `RequireAuth` |
| **Interceptors** | `shared/api/http.js` (JWT in, `ApiError` out) |
| **Code splitting** | `lazy(() => import('AdminPage'))` |
| **Error boundary** | `ErrorBoundary.jsx` |
| **Polling for eventual consistency** | `CheckoutPage` polls the booking until CONFIRMED; seat map refreshes every 10s |

## H. SOLID in one line each (with BookKaro examples)

- **S**ingle responsibility — `SeatMapService` only builds seat maps; `BookingService` only changes bookings.
- **O**pen/closed — new `PricingRule`, `NotificationChannel`, `PaymentGateway` or `PublicEndpoints` = new class, no edits.
- **L**iskov — any `PolicyKnowledgeBase` works wherever one is expected (keyword, pgvector, upgrading proxy).
- **I**nterface segregation — `BookingQueries` exposes 3 read methods, not the whole booking service.
- **D**ependency inversion — `BookingService` depends on `EventPublisher` (interface), not on Kafka.
