# Microservices building blocks: what we added, why, and how

> Prerequisite: [ARCHITECTURE.md](ARCHITECTURE.md) (the six services and their data).
> Each section follows the same pattern: **Problem → What we did → How (code) → Alternatives → Interview line.**

| # | Building block | BookKaro uses |
|---|---|---|
| 1 | [Repository layout](#1-repository-layout-one-repo-many-services) | monorepo, `common` + `contracts` libraries, one folder per service |
| 2 | [API gateway](#2-api-gateway) | Spring Cloud Gateway: routing, JWT check at the edge, Redis rate limit; behind Traefik on the server |
| 3 | [Service discovery](#3-service-discovery-why-no-eureka) | DNS names from Docker / Kubernetes - **no Eureka** |
| 4 | [Synchronous calls](#4-synchronous-calls-between-services) | `RestClient` + ready-made clients from `contracts` |
| 5 | [Resilience](#5-resilience-timeouts-and-circuit-breakers) | timeouts + Resilience4j circuit breaker per target service |
| 6 | [Asynchronous events](#6-asynchronous-events-kafka) | Kafka, one topic per publishing service ([KAFKA.md](KAFKA.md)) |
| 7 | [Reliable publishing](#7-reliable-publishing-the-transactional-outbox) | transactional outbox |
| 8 | [Duplicates](#8-duplicates-idempotency) | idempotent consumers + idempotency keys |
| 9 | [Distributed transactions](#9-distributed-transactions-saga) | choreographed saga with compensation |
| 10 | [Security](#10-security-user-tokens-and-service-tokens) | JWT verified by every service + short-lived SERVICE tokens for `/internal/**` |
| 11 | [Configuration](#11-configuration) | shared `bookkaro-common.yml` + env vars (12-factor) + ConfigMaps/Secrets |
| 12 | [Observability](#12-observability-across-services) | request id + OpenTelemetry traces across services, metrics per service |
| 13 | [Testing](#13-testing-microservices) | per-service tests with fakes for neighbours + an end-to-end smoke test |
| 14 | [Deployment](#14-deployment) | one image per service, Kubernetes Deployments, HPA, CI publishes images |

---

## 1. Repository layout: one repo, many services

```
backend/
├── pom.xml                  parent: lists modules + versions only
├── common/                  library: security, errors, outbox, Kafka, idempotency, ServiceClient, metrics
├── contracts/               library: events + small HTTP clients = the services' public "language"
└── services/
    ├── identity-service/    a normal Spring Boot app: controller/ service/ repository/ entity/ dto/ event/ config/
    ├── catalog-service/
    ├── booking-service/
    ├── payment-service/
    ├── notification-service/
    └── assistant-service/
```

- **Why one repo (monorepo)?** One `git clone`, one IDE window, one place to read. A change to a contract and both
  sides of it land in one pull request. Each service is still built, tested, packaged and deployed **on its own**
  (`./mvnw -pl services/booking-service -am verify`, one Docker image per service, one CI job per service).
- **Why `common`?** Without it, six services would copy-paste JWT parsing, the outbox, error handling... (the
  "microservice chassis" pattern). Keep it **technical only**: a business rule in `common` couples everyone again.
- **Why `contracts`?** Events and HTTP client classes are the agreements between teams. Putting them in one small
  library means the compiler tells you when a producer changes a field a consumer reads.
  *Trade-off:* a shared library couples release cycles. Big companies replace it with schema-first contracts (Avro /
  Protobuf + a schema registry, or OpenAPI-generated clients). Rule we follow: **add fields, never rename or remove**.
- **Alternative:** one Git repo per service (polyrepo). Better team autonomy, harder for learning and refactoring.

> Interview line: *"Monorepo for visibility, independent build and deploy per service; a thin technical chassis library
> and a contracts library, evolved backward-compatibly."*

## 2. API gateway

**Problem.** The browser would need to know six host names and ports, deal with CORS, and every service would be
exposed to the internet.

**What we did.** One entry point: **Spring Cloud Gateway**, a small Spring Boot app in
`backend/services/gateway-service`. Its **routing table** is plain YAML (`application.yml`):

```yaml
- id: booking
  uri: http://booking-service:8083                    # a DNS name = service discovery, no Eureka
  predicates: [ "Path=/api/v1/bookings/**,/api/v1/seat-maps/**,/api/v1/offers/**" ]
- id: no-such-api                                     # /internal/** is never public -> 404
  uri: forward:/gateway/not-found
  predicates: [ "Path=/api/**,/internal/**" ]
- id: frontend                                        # everything else: the React app
  uri: http://frontend:80
  predicates: [ "Path=/**" ]
```

Plus the cross-cutting edge concerns, each a small Java class or a built-in filter:

| Concern | How | Where |
|---|---|---|
| request id | `X-Request-Id` added if missing, returned to the caller, logged by every service | `RequestIdFilter` |
| JWT check at the edge | a forged/expired token gets 401 before it reaches any service | `EdgeJwtFilter` |
| rate limit | 20 req/s per visitor, bursts of 40, **counted in Redis** (shared by all gateway copies) | `RequestRateLimiter` + `RateLimitConfig` |
| size limit, timeouts | 2 MB body; 30 s default, 200 s for the AI, none for the live notification stream | `application.yml` |
| one origin | the browser only talks to the gateway: no CORS at all | - |

Every URL prefix has **exactly one owner**. That is why we renamed two URLs during the split:
`/shows/{id}/seat-map` → `/seat-maps/{id}` (seat maps belong to booking, shows to catalog) and
`/admin/...` → `/admin/catalog/...` (admin areas are owned per service).

**Where JWT is checked: twice, on purpose.** The gateway checks **authentication** (is this a real, unexpired
token signed by us?) and rejects bad ones early. Each service still verifies the token and decides
**authorization** ("may user 7 cancel booking 42?" needs the booking's data). A request that sneaks past the gateway
(another pod in the cluster) is still checked: zero trust. Requests without a token pass the gateway; each service
knows which of its endpoints are public.

**Options compared**

| Option | What it is | Good for | Why not (here) |
|---|---|---|---|
| **Spring Cloud Gateway** (our choice since Dec 2026) | a Spring Boot app that routes | Java filters, JWT check, rate limit with Redis, Spring-native, what Spring shops use | one more JVM (≈300 MB RAM, slower start than nginx) |
| **nginx** (what we used before) | reverse proxy + a config file | tiny (20 MB), starts in milliseconds | rules in nginx syntax, no Java logic, rate limit counted per copy |
| **Kubernetes Ingress** + ingress-nginx | K8s object `Ingress` + a controller | was the K8s standard for years | the community **ingress-nginx controller was retired in March 2026** (no more security fixes) |
| **Kubernetes Gateway API** (HTTPRoute) | the official successor of Ingress | portable, typed routes, header/weight-based routing (canary) | needs a controller installed (Envoy Gateway, NGINX Gateway Fabric, Traefik, Istio...) |
| Cloud gateway (AWS API Gateway, Azure APIM, Apigee) | managed | API keys, quotas, monetisation | paid, cloud-specific |

**In Kubernetes** the same gateway image runs as `deploy/kubernetes/base/apps/gateway.yaml`. On the server, Traefik (k3s's
Ingress controller) is the door from the internet: it handles the domain and HTTPS and hands every request to our
gateway, which does the routing. **Ingress first, gateway second:** the ingress belongs to the cluster (domains,
certificates), the gateway belongs to the application (API routes, users, limits).

> Interview line: *"The ingress terminates TLS and brings traffic into the cluster. Behind it, Spring Cloud Gateway
> handles the cross-cutting concerns: routing by path to the owning service, JWT validation, per-client rate limiting
> backed by Redis, request ids. The services still authorize each action themselves. Service discovery is
> Kubernetes DNS, so no Eureka."*

## 3. Service discovery: why no Eureka?

**Problem.** Services start, stop, scale and move. How does payment-service find booking-service?

**Approach A - client-side discovery (Spring Cloud Netflix Eureka).** Every instance registers itself in a registry
server (Eureka). A caller asks Eureka for the list of instances and load-balances itself (Spring Cloud LoadBalancer).
You need: a Eureka server (another app to run and keep highly available), the Eureka client in every service,
heartbeats, and `lb://booking-service` URLs.

**Approach B - platform discovery (what we use).** The platform already does it:

- **Kubernetes**: a `Service` named `booking-service` gets a stable DNS name and virtual IP. kube-proxy spreads traffic
  over the **ready** pods (readiness probe!). Pods come and go; the name never changes.
- **Docker Compose**: every container is reachable by its service name on the compose network.

So the code just calls `http://booking-service:8083`, configured as `BOOKING_SERVICE_URL`:

```yaml
# bookkaro-common.yml                                   # deploy/kubernetes/base/config.yaml
bookkaro.services.booking-url: ${BOOKING_SERVICE_URL:http://localhost:8083}    BOOKING_SERVICE_URL: http://booking-service:8083
```

| | Eureka (client-side) | Kubernetes DNS (server-side) |
|---|---|---|
| Extra infrastructure | Eureka server (HA!) | none - built into the platform |
| Code in each service | Eureka client dependency + config | a URL |
| Health-aware | heartbeats (~30 s delay) | readiness probes, near-instant |
| Load balancing | in the caller (Spring Cloud LoadBalancer) | kube-proxy / service mesh |
| Works outside K8s | yes (VMs, bare metal) | needs Docker / K8s (or Consul) |
| Language-neutral | Java-centric | any language |

**When would you still use Eureka (or Consul)?** Services on VMs without Kubernetes, or mixed environments.
On Kubernetes, adding Eureka duplicates what the platform does and creates two sources of truth.
(Spring Cloud Kubernetes exists if you want Spring abstractions on top of K8s discovery/ConfigMaps.)

> Interview line: *"On Kubernetes I use server-side discovery: Service DNS plus readiness probes. Eureka is
> client-side discovery for environments without an orchestrator."*

## 4. Synchronous calls between services

**What we did.** A tiny, readable client per service in `contracts`, built on one helper in `common`:

```java
// contracts/booking/BookingClient.java - payment-service and assistant-service use this
public Optional<PayableBooking> findPayable(long bookingId, long userId) {
    return http.find(PayableBooking.class, "/internal/v1/bookings/{id}/payable?userId={userId}", bookingId, userId);
}

// payment-service/config/ClientsConfig.java - "who do I call?" in ONE place
@Bean BookingClient bookingClient(ServiceClients clients, @Value("${bookkaro.services.booking-url}") String url) {
    return new BookingClient(clients.create("booking-service", url));
}
```

`ServiceClient` (common) adds to every call: the base URL (discovery), a **service token**, the `X-Request-Id`,
OpenTelemetry trace headers (from Spring's `RestClient.Builder`), connect/read **timeouts**, a **circuit breaker**,
and **error translation**: booking's `{"code":"SEATS_UNAVAILABLE"}` becomes the same `BookKaroException` in the
caller. The calling code reads like a local method call - the client implements the same interface
(`BookingQueries`) that booking-service implements internally.

Server side: a small `Internal*Controller` per service maps `/internal/v1/...` to the service methods.

**Alternatives:** OpenFeign (declarative, Spring Cloud), Spring HTTP Interfaces (`@HttpExchange`), gRPC (binary,
fast, schema-first - common for internal traffic at scale). We chose plain `RestClient` because every line is visible.

**Rule:** keep synchronous chains short. BookKaro's longest is assistant → booking. Never build a chain of five
services in one user request - latency adds up and availability multiplies down (99.9% ^ 5 = 99.5%).

## 5. Resilience: timeouts and circuit breakers

**Problem.** booking-service hangs. Without limits, payment-service threads wait forever, then payment hangs, then the
gateway... one slow service takes everything down (**cascading failure**).

**What we did** (`common/client/ServiceClients`, `PlatformConfig`):

- **Timeouts**: connect 2 s, read 10 s. Fail fast instead of waiting.
- **Circuit breaker** (Resilience4j) per target service: if ≥50% of the last 10 calls failed, stop calling for 20 s
  and fail immediately with `DEPENDENCY_UNAVAILABLE` (HTTP 503) - then let 2 trial calls through (half-open).
  4xx answers ("seat taken") do **not** count as failures - the other service is healthy, the request was wrong.
- Same pattern for external dependencies: payment gateways and each LLM model (`llm:<model>`).
- **Graceful degradation**: the assistant falls back to a smaller model, then to rules; the seat map does not need
  catalog at all (local projection).

**Retries** are deliberately NOT added to synchronous calls: a retried "hold seats" could hold twice. Retries happen
where they are safe - Kafka redelivery + idempotent consumers, and the outbox relay.
Also available in Resilience4j: bulkhead (limit concurrent calls), rate limiter, retry with backoff.

## 6. Asynchronous events: Kafka

One topic per publishing service; each service subscribes only to what it needs:

| Topic (owner) | Events | Subscribers (consumer group = service name) |
|---|---|---|
| `identity-events` | UserRegistered | notification |
| `catalog-events` | ShowScheduled, ShowCancelled | booking |
| `booking-events` | BookingConfirmed, BookingCancelled, BookingExpired, BookingConfirmationFailed | payment, notification |
| `payment-events` | PaymentSucceeded, PaymentFailed, PaymentRefunded | booking, notification |

Configured per service in `application.yml` (`bookkaro.events.kafka.publishes / subscribe`). The full story -
partitions, keys, consumer groups, delivery guarantees, what happens on failure - is in **[KAFKA.md](KAFKA.md)**.

The last hop, from notification-service to the user's open browser tab, is a **Server-Sent Events** stream
(`GET /api/v1/notifications/stream`) - see **[REALTIME_NOTIFICATIONS.md](REALTIME_NOTIFICATIONS.md)**.

## 7. Reliable publishing: the transactional outbox

**Problem (dual write).** `save(payment); kafka.send(PaymentSucceeded)` - if the app crashes between the two, the
money is taken but booking never hears about it. Sending first is worse: an event for a payment that rolled back.

**What we did.** The event is written to `platform.outbox_event` **in the same database transaction** as the
payment. `OutboxRelay` reads due rows every 500 ms (`SELECT ... FOR UPDATE SKIP LOCKED` so two replicas never send
the same row), sends them to Kafka, waits for the broker's ack, marks them `PUBLISHED`, retries with backoff otherwise.

Result: **at-least-once** delivery, never lost. Alternative: Debezium CDC reading the database log.

## 8. Duplicates: idempotency

At-least-once means **duplicates will happen** (a consumer crashes after doing the work but before committing the
Kafka offset). Two defences:

- **Idempotent consumer** - every listener starts with
  `if (!processed.firstTime(event.eventId(), "booking.payment-succeeded")) return;`
  The insert into `platform.processed_event` is in the same transaction as the listener's work.
- **Idempotency keys** for HTTP - the browser sends `Idempotency-Key` with "create booking" and "pay"; a retry
  returns the stored first response. Same idea as Stripe's API.
- Plus **natural idempotency**: webhooks and reconciliation complete a payment only if it is still `INITIATED`.

## 9. Distributed transactions: saga

There is no ACID transaction across `booking_db` and `payment_db` (2PC/XA is slow, fragile and unsupported by
Kafka). A **saga** is a sequence of local transactions, each publishing an event that triggers the next, with a
**compensating action** for each step that can fail later.

BookKaro's booking saga is described step by step in [ARCHITECTURE.md](ARCHITECTURE.md#4-how-the-services-work-together).
Compensation example: hold expired → `BookingConfirmationFailed` → payment-service refunds.

### Saga: choreography vs orchestration

| | Choreography (BookKaro) | Orchestration |
|---|---|---|
| Who decides the next step | each service reacts to events | one orchestrator sends commands |
| Coupling | low - payment does not know notification exists | services depend on the orchestrator |
| Seeing the whole flow | spread over listeners (needs docs + tracing) | in one place |
| Good for | 2-4 steps | many steps, timeouts, human tasks (Temporal, Camunda, AWS Step Functions) |

## 10. Security: user tokens and service tokens

- **identity-service issues** a JWT at login (HS256, 12 h). **Every service verifies** it with the shared secret -
  no call to identity per request. That is why JWT and microservices go together.
- **Authorization** stays in each service: `/api/v1/admin/**` needs ADMIN; "only the owner can cancel" is checked in
  booking's code where the business knowledge is.
- **Service-to-service**: `/internal/**` endpoints require role `SERVICE`. The caller's `ServiceClient` attaches a
  short-lived (10 min) service token (`JwtTokenService.serviceToken(...)`). A customer token gets 403 there; the
  gateway does not even route `/internal`. The user id travels as a parameter - the calling service already checked
  the customer's own token.
- **Production upgrades:** asymmetric keys (RS256) published on a JWKS endpoint or an auth server (Keycloak, Spring
  Authorization Server) so services hold only the public key; OAuth2 client-credentials for service tokens; mTLS via
  a service mesh (Istio, Linkerd); Kubernetes NetworkPolicies so only allowed pods can connect.

## 11. Configuration

- `common/src/main/resources/bookkaro-common.yml`: everything shared (pool, JPA, Kafka, JWT, metrics, logging),
  imported by each service with `spring.config.import: classpath:bookkaro-common.yml`.
- Each service's `application.yml`: only its name, port, database name, topics and own settings.
- Every environment value is an `${ENV_VAR:default}`: Compose sets them in `docker-compose.yml` (YAML anchor
  `x-spring-service`), Kubernetes in `services-config` (ConfigMap) and `bookkaro-secrets` (Secret).
- **Alternative:** Spring Cloud Config Server (central config with Git history and refresh). On Kubernetes,
  ConfigMaps + Secrets (+ External Secrets Operator / Vault for real secrets) usually make it unnecessary.

## 12. Observability across services

- `X-Request-Id`: created by the gateway, logged by every service (`[booking-service] [<id>]` in each log line), and
  forwarded on service-to-service calls by `ServiceClient`.
- **Distributed tracing** (OpenTelemetry): one trace shows gateway → assistant → booking → Postgres with timings.
  Grafana (http://localhost:3001) → Tempo.
- **Metrics** per service (`application` tag = service name): latency percentiles, outbox backlog, events delivered,
  circuit breaker state. See [OBSERVABILITY.md](OBSERVABILITY.md).
- **Health**: `/actuator/health/liveness` and `/readiness` drive Kubernetes restarts and traffic.

## 13. Testing microservices

| Level | What | Where |
|---|---|---|
| Unit | pricing, refunds, best seats, intent parser, JWT, topics, ServiceClient | `src/test/.../*Test.java` |
| Architecture | layering inside each service (ArchUnit) | `<service>/ArchitectureTest.java` |
| Service integration | ONE service + real Postgres (Testcontainers); **neighbours replaced by fakes**: events in with `receive(...)`, events out checked in the outbox, HTTP neighbours as `@Primary` fakes (`FakeBookingService`, `FakeServices`) | `src/test/.../it/*IT.java` |
| End-to-end | the whole system in Docker Compose, `scripts/smoke-test.sh` through the gateway (holds, payments, a 20-way seat race, refunds) | CI job `e2e` |

Why fakes and not starting all services in each test? Fast, deterministic tests that a team can run alone.
The step up is **consumer-driven contract tests** (Pact / Spring Cloud Contract): the consumer's expectations are
verified against the provider's build. See [CI_CD.md](CI_CD.md#2-the-tests-what-each-kind-proves).

## 14. Deployment

- One Dockerfile builds any service: `docker build --build-arg SERVICE=booking-service backend`.
- Docker Compose: `docker compose up -d --build` (all services, Postgres, Kafka, Redis, gateway, frontend).
- Kubernetes: one `Service` + `Deployment` per service (`deploy/kubernetes/base/apps/`), an init container that creates the
  service's own database, probes, resource requests/limits, HPA for booking and catalog. See [KUBERNETES.md](KUBERNETES.md).
- CI builds and tests each service in parallel, runs the end-to-end test, then publishes 8 images to GHCR.
  See [CI_CD.md](CI_CD.md).

## Patterns checklist (for revision)

API Gateway · Service discovery (server-side) · Database per service · Shared-nothing data (references by value) ·
Event-carried state transfer (projection) · Publish/subscribe · Transactional outbox · Idempotent consumer ·
Idempotency key · Saga (choreography) + compensating transaction · Circuit breaker · Timeout · Graceful degradation ·
Service token (client credentials) · Externalized configuration · Health check API · Distributed tracing +
correlation id · Microservice chassis (`common`) · Consumer-side fakes in tests · Strangler-fig migration (how we got
here: [MONOLITH_TO_MICROSERVICES.md](MONOLITH_TO_MICROSERVICES.md)).

## When NOT to use microservices

Be ready to say this in an interview - it shows judgment:
a small team, an unclear domain, or no automation (CI/CD, monitoring, containers) → start with a **modular monolith**.
Microservices trade code complexity for **operational** complexity: networks fail, data is eventually consistent,
debugging needs tracing, and you run many deployments. BookKaro started as a modular monolith and was split once
the boundaries were proven - the recommended path.
