# Interview guide - explain BookKaro like a senior engineer

> How to use: learn the pitch, then for each topic be able to say **what → why → how (where in code) → trade-off**.
> The trade-off is what makes an answer senior. Deeper reading is linked in every section.

## 1. The 2-minute pitch

> "BookKaro is a BookMyShow-style ticketing platform I use to practise full-stack engineering. The backend is six
> Spring Boot 4 microservices - identity, catalog, booking, payment, notification and an AI assistant - each with its
> own Postgres database, behind a Spring Cloud Gateway, running on Docker Compose or Kubernetes.
>
> The hardest part is booking: thousands of people clicking the same seat. I solved double booking with one atomic
> conditional UPDATE, and seats are *held* for 8 minutes while the customer pays.
>
> Booking and payment are separate services, so there is no shared transaction: they run a choreographed saga over
> Kafka - PaymentSucceeded confirms the seats; if the hold had expired, booking publishes a failure and payment
> refunds automatically. Events are never lost thanks to a transactional outbox, and consumers are idempotent because
> Kafka delivers at least once.
>
> The AI assistant uses Spring AI with tool calling and RAG: it can find shows and hold seats, but money only moves
> after the customer clicks Confirm - human in the loop. It also exposes the same tools as an MCP server.
>
> Each service has unit, ArchUnit and Testcontainers tests; CI runs an end-to-end smoke test of the whole system and
> publishes an image per service to GHCR. The React frontend uses TanStack Query and feature folders."

Shorter 30-second version: *six Spring Boot microservices with database-per-service, Kafka saga with outbox, atomic
seat holds, Spring AI agent with human confirmation, Kubernetes + GitHub Actions.*

## 2. Questions by topic

### Microservices & architecture ([ARCHITECTURE.md](ARCHITECTURE.md), [MICROSERVICES.md](MICROSERVICES.md))

**Q: How did you decide the service boundaries?**
By business capability / bounded context, each owning its data: identity (who), catalog (what's on), booking
(which seats are yours), payment (money), notification, assistant. Test: could a team own it and deploy it alone?
Different load profiles too: catalog is read-heavy and cached, booking is write-heavy and consistency-critical.
*Where:* `backend/services/*`. *Trade-off:* "seat" exists in catalog (furniture) and booking (inventory per show) -
two models on purpose.

**Q: Why not one shared database?**
Shared tables couple services at the deepest level - a schema change breaks others, and you can't deploy alone.
Database per service; booking keeps a projection of show data from catalog's events. *Cost:* no joins/transactions
across services → events, sagas, eventual consistency.

**Q: Monolith or microservices - which would you start with?**
A modular monolith, until boundaries are proven and teams/scale need independent deploys. BookKaro did exactly that
([MONOLITH_TO_MICROSERVICES.md](MONOLITH_TO_MICROSERVICES.md)). Microservices cost network failures, eventual
consistency, more memory, tracing to debug.

**Q: Sync or async communication?**
Async events by default ("tell"); sync HTTP only when the caller cannot continue without the answer ("ask") -
payment must know the booking amount before charging. Sync calls get timeouts + circuit breakers.
*Where:* `contracts/booking/BookingClient`, `common/client/ServiceClient`.

**Q: How do services find each other? Why no Eureka?**
Kubernetes Service DNS (`booking-service:8083`) + readiness probes = server-side discovery built into the platform.
Eureka is client-side discovery; on K8s it duplicates the platform. Eureka/Consul make sense on VMs.

**Q: What does your API gateway do?**
Single entry point; routes `/api/v1/<area>` to the owning service; rate limiting, request id, timeouts, one origin
(no CORS); `/internal/**` never exposed; JWT checked at the edge; rate limit per visitor counted in Redis.
Spring Cloud Gateway, the same image in Docker Compose and Kubernetes, behind Traefik (Ingress + HTTPS) on the
server. Service discovery is DNS (Docker / Kubernetes), so no Eureka.

**Q: How is security handled across services?**
identity issues a JWT; every service verifies it locally (stateless, no call to identity). Authorization in each
service. `/internal/**` needs a short-lived SERVICE token. Next steps: RS256/JWKS, OAuth2 client credentials, mTLS.

**Q: What happens if booking-service is down?**
Browsing still works (catalog). Payment can't start (sync call → 503 fast thanks to the circuit breaker, not a hang).
Events for booking wait in Kafka and are processed when it comes back. Notifications still arrive for others.

### Data consistency ([KAFKA.md](KAFKA.md))

**Q: How do you prevent double booking?** `UPDATE show_seat SET status='HELD' ... WHERE id IN (...) AND
status='AVAILABLE'`, compare updated-rows with requested. The database serialises one statement; the loser gets 409.
No `synchronized` (useless across pods), no distributed lock. Tested with 40 concurrent threads (`SeatConcurrencyIT`).

**Q: Explain your saga.** hold → payment charges → `PaymentSucceeded` → booking confirms → `BookingConfirmed` →
notification. Compensation: hold expired → `BookingConfirmationFailed` → payment refunds. Choreography (no
orchestrator) because the flow is short; I'd use Temporal/Camunda orchestration for long flows.

**Q: Dual-write problem?** Outbox: event row in the same DB transaction, relay publishes to Kafka with retries,
`SKIP LOCKED` so replicas don't double-send. Alternative: Debezium CDC.

**Q: Exactly-once?** At-least-once + idempotent consumers (`processed_event` table, same transaction) = effectively
once. Idempotency keys for HTTP retries (`Idempotency-Key` header, like Stripe).

**Q: Kafka ordering and scaling?** Key = aggregate id (`booking-981`) → same partition → ordered. Consumer group per
service; more pods in the same group share partitions (max = partition count, 3 here).

**Q: Seat hold expiry with many pods?** Hold timestamp makes seats available immediately in queries; a scheduler
cleans up, guarded by a Postgres advisory lock so only one pod runs it.

### Spring Boot / Java

**Q: Why records for DTOs and events?** Immutable, concise, safe to share between threads and services.
**Q: Transactions and remote calls?** Never hold a DB transaction during a payment provider call - save attempt,
call outside, save result (`PaymentService`).
**Q: `open-in-view=false` why?** Forces DTOs to be built inside the transaction; prevents N+1 and lazy-loading surprises (found a real bug).
**Q: Virtual threads?** Enabled: cheap blocking I/O for DB, HTTP and slow LLM calls.
**Q: How do you test?** Pyramid: unit → ArchUnit → Testcontainers per service with fakes for neighbours → e2e smoke
([CI_CD.md](CI_CD.md#2-the-tests-what-each-kind-proves)). Next: contract tests (Pact).

### Gen AI ([GEN_AI.md](GEN_AI.md))

**Q: How does the assistant book safely?** Tools can only *prepare* (hold seats, quote a refund) and create a
PendingAction; money moves only when the human confirms - plain Java, no LLM. Protects against hallucination and
prompt injection.
**Q: What is RAG and why?** Retrieve relevant policy chunks, put them in the prompt, answer from them - no
hallucinated refund rules, updatable without retraining. Keyword search (TF-IDF); a vector store is the next step for large document sets.
**Q: Slow model?** 60 s timeout → smaller model → deterministic rules; circuit breaker per model. Free options:
Groq/Gemini (OpenAI-compatible API) or local Ollama.
**Q: What is MCP?** A standard protocol to expose tools/resources/prompts to any AI client (Claude Desktop, IDEs);
BookKaro reuses the chat tools, with read-only/destructive hints.

### Frontend ([REACT_FOR_BACKEND_ENGINEERS.md](REACT_FOR_BACKEND_ENGINEERS.md))

**Q: State management?** Server state in TanStack Query (cache, refetch, invalidation), app-wide state in small
contexts (auth, city), local state with `useState`/`useReducer`. No Redux needed.
**Q: Performance?** `React.memo` on the 200+ seat buttons + `useCallback`/`useMemo`; lazy-loaded admin and help pages.
**Q: HOC?** `withAuth(AdminPage, {admin:true})`, `withErrorBoundary(AssistantWidget)`; hooks are the modern default.
**Q: Real-time updates?** Server-Sent Events: one long HTTP response the server writes into; pushed after the DB
commit, 25 s heartbeat, `fetch` instead of `EventSource` so the JWT goes in a header, Redis pub/sub to scale past one
instance ([REALTIME_NOTIFICATIONS.md](REALTIME_NOTIFICATIONS.md)).

### DevOps ([KUBERNETES.md](KUBERNETES.md), [CI_CD.md](CI_CD.md))

**Q: How is it deployed?** One image per service; Kubernetes Deployment + Service each, probes, resource requests,
HPA for booking/catalog, init container creates each service's database; Kustomize overlays per environment.
**Q: CI/CD?** Parallel test job per service, e2e with Docker Compose, Trivy scan, publish to GHCR on main with SHA
tags; next GitOps with Argo CD and canary.
**Q: Liveness vs readiness?** Liveness failing → restart; readiness failing → no traffic (e.g. still warming up).
**Q: Observability?** Request id through gateway and services, service name in logs, OpenTelemetry traces across
services, Micrometer metrics per service, Grafana LGTM.

## 3. System design: "Design BookMyShow" in 45 minutes

1. **Requirements (5 min)** - browse movies by city, see shows, seat map, hold + pay, ticket, cancel/refund, admin
   schedules shows. Non-functional: **no double booking** (strong consistency for seats), browsing at huge scale
   (eventual is fine), payment reliability, peak spikes (blockbuster release).
2. **Estimates** - reads ≫ writes (100:1), spikes at release time → cache catalog, queue-friendly writes.
3. **Services & data (10 min)** - the six services above, database per service. Draw the
   [ARCHITECTURE](ARCHITECTURE.md#1-the-big-picture) picture.
4. **Deep dive: seat booking (10 min)** - seat inventory per show; hold with TTL via atomic conditional update;
   expiry; idempotency key on hold; at very high scale: shard by show id, or Redis `SETNX` per seat as a front
   cache with DB as truth, virtual waiting room for blockbuster launches.
5. **Deep dive: payment (5 min)** - saga, outbox, webhooks + reconciliation job, idempotent completion, compensation.
6. **Scale & reliability (5 min)** - CDN for posters/static, Redis cache for catalog, read replicas, HPA, Kafka
   partitions, circuit breakers, rate limiting at the gateway, multi-AZ.
7. **Observability & ops** - tracing, SLOs (p99 hold < 300 ms), alerts on outbox backlog and payment failure rate.
8. **Trade-offs to mention** - choreography vs orchestration, eventual consistency in UI, cost of microservices.

## 4. STAR stories (behavioural rounds)

**Splitting the monolith**
- *S:* a working modular monolith, but the AI part's slow, heavy LLM calls could hurt booking, and I wanted
  independent deploys.
- *T:* split into services without losing functionality or tests.
- *A:* boundaries already enforced (schema per module, api packages, events) → moved modules to services, added a
  gateway, internal APIs with service tokens, topic-per-service Kafka, per-service tests with fakes, an e2e job.
- *R:* six independently deployable services, all flows working, 86+ backend tests + an end-to-end smoke test; the
  AI is isolated from booking.

**The double-booking race**
- *S:* two customers can click the same seat in the same millisecond. *T:* guarantee one winner across many pods.
- *A:* replaced read-then-write with one conditional UPDATE + row count check; wrote a 40-thread test and a 20-request
  smoke race. *R:* exactly one 201, others 409, no locks to manage.

**The slow local AI**
- *S:* on a laptop CPU the model took over a minute; users saw timeouts and 1000% CPU.
- *T:* keep AI as the priority but never fail the user.
- *A:* per-model timeout with real cancellation (JDK HTTP client), fallback to a smaller model, then rules; capped
  Ollama CPUs; added free cloud options (Groq, Gemini).
- *R:* answers within ~60 s worst case, laptop stays usable, zero-cost options.

**A bug caught by integration tests**
- *S/T:* admin show cancellation returned 500 only against a real DB. *A:* found a lazy-loading access outside the
  transaction; services now return DTOs. *R:* class of bug eliminated; argument for Testcontainers over mocks.

## 5. Numbers to remember

6 services · 6 databases · 4 Kafka topics × 3 partitions · hold 8 min · seat race: 40 threads → 1 winner ·
AI timeout 60 s per model · JWT 12 h, service token 10 min · circuit breaker: 50% of last 10 calls, open 20 s ·
outbox relay every 500 ms · 8 Docker images.
