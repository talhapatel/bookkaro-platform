# How we split the modular monolith into microservices

> BookKaro version 1 was a **modular monolith**: one Spring Boot app with strict internal modules. Version 2 is six
> microservices. This page is the story of the split - a great interview story ("tell me about a migration") and a
> recipe you can reuse. Why we did it at all: [DECISIONS.md ADR-001](DECISIONS.md#adr-001).

## 1. Why the split was cheap

The monolith had been built "microservice-ready", so most of the work was moving files:

| Already in the monolith | Became |
|---|---|
| one Postgres **schema** per module, no cross-schema foreign keys | one **database** per service (same tables) |
| module `api` packages (interfaces, records, events), enforced by ArchUnit | the `contracts` library |
| integration events + transactional outbox, optional Kafka transport | Kafka between services (same listeners) |
| idempotent consumers | essential now that Kafka redelivers |
| stateless JWT | every service verifies tokens on its own |
| config by env vars, health probes | one image per service, same Kubernetes probes |

Lesson: **modularity first, distribution second.** If modules share tables or call each other's internals, a split
turns into a rewrite.

## 2. The recipe (Strangler Fig, one service at a time)

In this repository we did all steps in one commit (it is a learning project with no live users). With real traffic you
would ship them one by one, each step safe to deploy on its own. The *Strangler Fig* pattern: put a routing layer in front, move one capability at a time behind it, until the old
system is gone. The gateway is that routing layer - the browser never noticed the change.

1. **Gateway first.** Put a gateway in front of the monolith, route `/api/**` to it. From now on, moving a URL prefix to
   a new service is one line in `gateway/default.conf.template`.
2. **notification** (easiest - it only consumes events). New Spring Boot app, copy its package, its own database,
   `EVENTS_TRANSPORT=kafka` with its own consumer group. Delete it from the monolith. Nobody called it, so nothing
   else changed. It needs user emails → `IdentityClient` over HTTP.
3. **catalog.** Booking already learned about shows from events (`ShowScheduled`), so only the assistant needed a
   remote `CatalogClient`. Route `/api/v1/movies`, `/cities`, `/venues`, `/shows`, `/admin/catalog` to it.
4. **payment.** Its one synchronous need ("how much is booking 42?") became `BookingClient.findPayable` with a
   timeout and circuit breaker; everything else was already events (the saga).
5. **identity.** Login issues the same JWT; other services already verified tokens without calling it.
6. **assistant.** The AI's tools call catalog, booking and payment through their clients - the AI is now just
   another client of the platform, isolated so a slow model cannot hurt booking.
7. What is left (seats, holds, bookings) **is** booking-service. The monolith is gone.

## 3. Things that had to change (the interesting part)

| Change | Why |
|---|---|
| `/shows/{id}/seat-map` → `/seat-maps/{id}`, `/admin/*` → `/admin/catalog/*` | a URL prefix must have exactly ONE owning service for the gateway to route it |
| new `/internal/v1/**` controllers per service | in-process method calls became HTTP calls; kept off the public API |
| SERVICE role + service tokens | internal endpoints must not be callable with a customer token |
| one Kafka topic per publishing service (was one shared topic) | clear ownership; consumers subscribe only to what they need |
| consumer group = service name | every service gets every event it subscribed to; replicas share the work |
| demo data seeded per service (users / catalog / coupons) | no service may write another's database - even for demo data |
| integration tests per service with fakes, plus an end-to-end smoke test | a test can no longer reach into another service's tables |
| one Docker image per service, 6 Kubernetes Deployments | independent deploy and scaling |
| request id forwarded between services, service name in every log line | debugging across processes |

## 4. What got harder (be honest in interviews)

- **Memory and startup:** 6 JVMs (~300-500 MB each) instead of one. Mitigations: small heaps, SerialGC,
  `TieredStopAtLevel=1`, or GraalVM native images / Spring AOT.
- **Consistency:** a booking is "confirming" for a moment (Kafka hop). The UI handles it.
- **Testing:** the full flow needs all services → the end-to-end job in CI.
- **Debugging:** you need the request id and traces (Grafana Tempo) to follow one request.
- **Local development:** `docker compose up -d --build` starts everything; for IDE work, run one service and the rest in Docker.

## 5. What we would do next at scale

- Contract tests (Pact) so teams can deploy independently with confidence.
- Avro/Protobuf events with a schema registry instead of shared Java records.
- An outbox via CDC (Debezium) instead of polling.
- Separate database servers and credentials per service; NetworkPolicies; mTLS via a service mesh.
- GitOps deploys (Argo CD) with per-service versions.
