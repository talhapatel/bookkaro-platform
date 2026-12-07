# From modular monolith to microservices

The code is prepared so that a split is mostly **moving files and changing configuration**, not rewriting.

## What is already microservice-ready

| Ready | How |
|---|---|
| Separate data | each module owns a Postgres schema, no cross-schema foreign keys |
| Explicit contracts | `-api` Maven modules (interfaces, records, events) |
| Async messaging | events go through an outbox and can already travel over Kafka (`EVENTS_TRANSPORT=kafka`) |
| Idempotent consumers | every listener dedupes by event id → safe with Kafka redelivery |
| Stateless auth | any service can validate the JWT on its own |
| Config via env vars | 12-factor, the same image runs anywhere |
| Health probes | `/actuator/health/liveness` and `/readiness` for Kubernetes |

## Step-by-step (Strangler Fig: one service at a time)

### Step 1 — extract **notification** (easiest: it only consumes events)

1. Create `services/notification-service/pom.xml` (Spring Boot app) depending on
   `notification-core`, `bookkaro-common`, Flyway, Postgres driver.
2. Add `NotificationServiceApplication` in package `com.hungrycoders.bookkaro`.
3. Give it its own database (copy the `notification` schema migration; Flyway location `db/migration/notification` + `platform`).
4. Run it with `EVENTS_TRANSPORT=kafka` and `spring.application.name=notification-service`
   → `KafkaEventBridge` joins its **own consumer group** and receives every event.
5. Remove `notification-core` from `bookkaro-app`. Done — nothing else changes.

It still needs user emails: replace the in-process `UserDirectory` with an HTTP adapter (Step 2 pattern)
or, better, keep a local copy of users from the `UserRegistered` event (event-carried state transfer).

### Step 2 — extract **catalog**: replace an in-process port with an HTTP client

Booking already talks to catalog only through events. The assistant uses `CatalogQueries`; give it a
remote implementation in a small `catalog-client` module:

```java
@Component
@ConditionalOnProperty(name = "bookkaro.catalog.mode", havingValue = "remote")
class CatalogQueriesHttpClient implements CatalogQueries {

    private final RestClient http;

    CatalogQueriesHttpClient(RestClient.Builder builder, @Value("${bookkaro.catalog.url}") String url) {
        this.http = builder.baseUrl(url).build();
    }

    @Override
    public Optional<ShowSnapshot> findShow(long showId) {
        try {
            return Optional.ofNullable(http.get().uri("/internal/v1/shows/{id}", showId)
                    .retrieve().body(ShowSnapshot.class));
        } catch (HttpClientErrorException.NotFound e) {
            return Optional.empty();
        }
    }
    // ... other methods; wrap them with a circuit breaker + timeout + retry
}
```

Same interface → **zero changes** in the assistant. This is why ports matter.

### Step 3 — payment and booking

- Payment calls `BookingQueries.findPayable` synchronously → becomes an HTTP call (or carry the amount
  in a `BookingHeld` event to remove the call entirely).
- The saga is already choreographed with events, so it keeps working over Kafka.
- Consider an **orchestrated saga** (a `BookingSaga` state machine or Temporal) once flows get longer.

### Step 4 — platform pieces you now need

| Need | Typical choice |
|---|---|
| One public entry point, routing, rate limits | Spring Cloud Gateway / Kong / NGINX ingress |
| Auth server issuing tokens (RS256 + JWKS) | Keycloak / Spring Authorization Server |
| Service discovery | Kubernetes Services (or Eureka) |
| Central config & secrets | Kubernetes ConfigMaps/Secrets, Vault |
| Distributed tracing | OpenTelemetry + Tempo/Jaeger (propagate `traceparent`) |
| Logs & metrics | Loki/ELK, Prometheus + Grafana |
| Contract testing | Spring Cloud Contract / Pact for the `-api` contracts |
| Schema evolution for events | Avro/Protobuf + Schema Registry; never remove fields, only add |

## Things that get HARDER after the split (be ready to discuss)

- **Consistency** — no more single DB transaction across modules; sagas + compensations everywhere.
- **Querying across services** — "bookings with movie details" needs API composition or a read model.
- **Latency & failure** — every sync call needs timeout, retry with backoff, circuit breaker, fallback.
- **Testing** — end-to-end tests need many services; rely on contract tests + Testcontainers.
- **Ops** — N pipelines, N dashboards, N on-call runbooks.

**Rule of thumb:** split a module when it has a *different* scaling, release cadence, team or technology
need — not because microservices are fashionable.
