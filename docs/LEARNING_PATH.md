# Learning path (2 weeks) + exercises

Goal: be able to **explain, change and defend** every part of this system in a Full-Stack Java + Gen AI interview.
Start with [START_HERE.md](START_HERE.md); the full interview prep is in [INTERVIEW_GUIDE.md](INTERVIEW_GUIDE.md).

## Two-week plan (1–2 hours a day)

| Day | Read / do | Explain out loud afterwards |
|---|---|---|
| 1 | `./run.sh`, the Help page scenarios, [ARCHITECTURE.md](ARCHITECTURE.md) | What happens from "click seat" to "e-ticket"? Which services are involved? |
| 2 | `backend/pom.xml`, `contracts/`, `gateway/default.conf.template`, [MICROSERVICES.md](MICROSERVICES.md) | Why these six services? How does a URL find its service? Why no Eureka? |
| 3 | `common/error`, `common/security`, `identity-service` | How is a JWT created, sent, verified by EVERY service? Service tokens? Why 404 for others' bookings? |
| 4 | `catalog/entity` + `MovieSpecifications` + `CatalogBrowseService` | N+1 problem and JOIN FETCH; Specification pattern; cache-aside |
| 5 | `booking/entity` (Booking, BookingStatus, ShowSeat) + `booking/rules` | Aggregate root, state machine, why no setters |
| 6 | `ShowSeatRepository.claim`, run `scripts/smoke-test.sh` | 3 ways to prevent double booking and their trade-offs |
| 7 | Pricing package + `PricingEngineTest` | Strategy vs Chain of Responsibility; add a weekend surcharge rule |
| 8 | `common/event/*`, outbox tables in Postgres | Dual-write problem, outbox, at-least-once, idempotent consumer |
| 9 | `PaymentService`, `RefundListener` | Saga, compensation, why no remote call inside a transaction |
| 10 | [KAFKA.md](KAFKA.md), Kafka UI, the 3 experiments there | Topics per service, keys and ordering, consumer groups, what if a service is down? |
| 11 | `assistant/rag/*`, `PolicyRetrievalTest` | RAG pipeline, embeddings, chunking, evaluation |
| 12 | `BookKaroTools`, `AssistantService`, MCP curl calls | Tool calling loop, memory, guardrails, fallback |
| 13 | Frontend + [REACT_FOR_BACKEND_ENGINEERS.md](REACT_FOR_BACKEND_ENGINEERS.md) | Server vs client state, memo/useCallback on the seat map, HOCs, idempotency key per click |
| 14 | `k8s/`, `.github/workflows/ci.yml`, [CI_CD.md](CI_CD.md), [MONOLITH_TO_MICROSERVICES.md](MONOLITH_TO_MICROSERVICES.md) | Deploy with `scripts/k8s-up.sh`; tell the migration story; do the 2-minute pitch |

## Hands-on exercises (each one touches a real pattern)

1. **Weekend surcharge** — new `PricingRule` adding ₹20/ticket on Sat/Sun. Unit-test it. *(Open/Closed)*
2. **Movie reviews - a 7th microservice** — copy `notification-service` as a template → `review-service` (port 8087,
   `review_db`, V70 migration). Only users with a CONFIRMED booking may review → subscribe to `booking-events`,
   keep a local table of who saw what. Add it to the pom, compose, the gateway table and k8s. *(new service + events)*
3. **Max 2 active holds per user** — enforce in `BookingService.hold`. Where should the rule live and why?
4. **Wishlist / "notify me"** — when `ShowScheduled` arrives for a movie a user wished for, notify them.
5. **Redis seat-lock variant** — implement holding with `SET seat:{showId}:{seatId} {bookingId} NX PX 480000`
   behind a `SeatLockPort`; compare with the SQL approach.
6. **Testcontainers** — integration test that starts Postgres, runs Flyway, and fires 50 concurrent holds.
7. **Assistant tool** — `topRatedMovies(city)`; then a RAG eval that checks the final answer text.
8. **Contract test** — add Pact (or Spring Cloud Contract) between payment-service (consumer) and booking-service (provider) for `/internal/v1/bookings/{id}/payable`.
9. **Spring Cloud Gateway** — replace the nginx gateway with a Spring Cloud Gateway service and compare (RAM, start time, code).
10. **Dead-letter topic** — configure a `DefaultErrorHandler` with backoff + `DeadLetterPublishingRecoverer` in `common` and test it.

## Interview questions answered with this codebase

**Q: How do you prevent two users from booking the same seat?**
A conditional `UPDATE ... WHERE status='AVAILABLE'` (`ShowSeatRepository.claim`). The DB row lock serialises
concurrent updates; we compare updated rows with requested seats and roll back on mismatch. Alternatives:
`SELECT ... FOR UPDATE` (pessimistic, holds locks longer), `@Version` (optimistic, needs retries),
Redis `SETNX` with TTL (fast, but a second source of truth).

**Q: What if the payment succeeds but the seat hold already expired?**
Booking can't confirm, so it publishes `BookingConfirmationFailed`; payment refunds (compensating transaction).
That's a choreographed saga.

**Q: How do you publish an event reliably after a DB commit?**
Transactional outbox: insert the event in the same transaction, a relay delivers it later with retries.
Consumers are idempotent because delivery is at-least-once.

**Q: The mobile app retried "Pay" after a timeout. Did we charge twice?**
No — `Idempotency-Key` header: the first result is stored and replayed. Also a partial unique index allows
only one successful payment per booking.

**Q: Modular monolith vs microservices?**
Same boundaries and data ownership; one deployable vs many. Start modular, split when parts need independent
scaling/deploys or isolation. BookKaro did exactly that - see MONOLITH_TO_MICROSERVICES.md.

**Q: Why JWT and where would you keep it in the browser?**
Stateless — every service verifies it without a session store. Here: localStorage (simple). Safer: httpOnly
cookie + CSRF protection, short-lived access tokens + refresh tokens.

**Q: How do you avoid N+1 queries?**
`JOIN FETCH` / `@EntityGraph` in repository queries (`ShowRepository.search`), `open-in-view=false`
so lazy loading can't sneak into controllers.

**Q: How does caching work and what is NOT cached?**
Cache-aside with `@Cacheable` on catalog reads, `@CacheEvict` on admin writes, Redis TTL 10 min.
Seat maps are never cached — they change every second.

**Q: Explain RAG in one minute.**
Chunk documents, embed chunks into vectors, store in pgvector. For a question: embed it, find nearest chunks,
put them in the prompt as context, instruct the model to answer only from context and cite sources.

**Q: How do you stop an LLM from hallucinating showtimes?**
It must call tools for live data (system prompt rule), tool results are the source of truth, and the UI shows
the real show cards from tool results, not from model text.

**Q: How do you secure tool calling?**
Read-only tools, user identity taken from the JWT (not from model arguments), rate limits, timeouts, and a
human confirmation for anything that moves money.

**Q: What happens if Ollama/OpenAI is down?**
Timeout + circuit breaker → fallback answer from keyword RAG / popular movies. RAG itself upgrades from
keyword to vector search when the embedding model comes back (`UpgradingKnowledgeBase`).

**Q: How would you test this?**
Unit tests for pure logic (pricing, refund policy, state machine, layout builder, tools), ArchUnit for
architecture rules, Testcontainers integration tests against a real Postgres through MockMvc (including a
40-thread seat race), a smoke test for the running system, and CI running all of it on every push.
See TESTING_AND_CI.md - the ITs even caught a real LazyInitializationException bug.

**Q: How do you integrate a payment gateway safely?**
Server creates the order with the amount (browser can't change it), the customer pays on the provider's
hosted page/popup (no card data on our servers), we verify the HMAC signature of the result, also accept a
signed webhook, and run a reconciliation job for anything lost. Completion is idempotent. See PAYMENTS.md.

**Q: Liveness vs readiness probe? Deployment vs StatefulSet?** See KUBERNETES.md section 13.

**Q: What changes when you run 3 instances of a service?**
Scheduled jobs would run 3 times -> `ClusterLock` (advisory lock). In-memory rate limits and chat memory
would be per instance -> Redis and Postgres. The outbox relay already uses `FOR UPDATE SKIP LOCKED`.
Caches move to Redis. Sessions don't exist (stateless JWT), so any instance can serve any request.

**Q: How do you know it works in production?**
Golden signals per endpoint (rate, errors, p95 latency), business metrics (bookings, payment success
ratio, outbox backlog), distributed traces, and logs correlated by trace id - with alerts on SLOs.
See OBSERVABILITY.md.
