# Testing strategy

> The pipeline that runs these tests is explained in [CI_CD.md](CI_CD.md).

## The test pyramid for microservices

```
            ▲  few, slow, most realistic
            │   e2e: scripts/smoke-test.sh ..... ALL services in Docker, through the gateway (incl. a 20-way seat race)
            │   *IT (Testcontainers) .......... ONE service + real Postgres, neighbours replaced by fakes / events
            │   ArchitectureTest (ArchUnit) ... layers inside each service
            │   *Test (JUnit) ................. pure business logic, milliseconds each
            ▼  many, fast
```

| Kind | Run with | Needs | Examples |
|---|---|---|---|
| Unit | `./mvnw test` | nothing | `PricingEngineTest`, `BestSeatFinderTest`, `BookingLifecycleTest`, `ScreenLayoutBuilderTest`, `JwtTokenServiceTest`, `ServiceClientTest`, `EventTopicsTest`, `IntentParserTest`, `PolicyRetrievalTest`, `RazorpayGatewayTest`, `StripeGatewayTest` |
| Architecture | `./mvnw test` | nothing | `ArchitectureTest` in every service |
| Integration | `./mvnw verify` (Failsafe, `*IT`) | Docker | `BookingFlowIT`, `SeatConcurrencyIT`, `PaymentFlowIT`, `HostedPaymentIT`, `CatalogIT`, `IdentityIT`, `NotificationIT`, `AssistantBookingIT`, `McpServerIT` |
| Frontend | `npm test` (Vitest) | nothing | `seatSelection.test.js`, `format.test.js`, `withErrorBoundary.test.jsx` |
| End-to-end | `scripts/smoke-test.sh` | running system (`./run.sh`) | browse → hold → declined card → UPI → CONFIRMED → race → cancel → refund → notifications → AI |

One service only: `./mvnw -pl services/payment-service -am verify`.

## How a service is tested on its own

Every service has `src/test/java/com/hungrycoders/bookkaro/it/IntegrationTest.java`:

- `@SpringBootTest` boots **that service** against a real **`pgvector/pgvector:pg17`** container (Testcontainers,
  `@ServiceConnection`), Flyway creates its schema, MockMvc calls it through the real security filters.
- `bookkaro.events.transport=in-process` - no Kafka needed; the same listeners run.
- The **other services are not running**. The test stands in for them exactly the way they talk to us:

| Neighbour talks to us via... | In the test | Example |
|---|---|---|
| a Kafka event | `receive(new PaymentSucceeded(...))` - goes through our outbox to our listeners | `BookingFlowIT`, `ShowCancellationIT`, `NotificationIT` |
| a duplicate Kafka event | `redeliver(sameEvent)` - same eventId, must be ignored | `BookingFlowIT.duplicatePaymentEventsConfirmOnlyOnce` |
| a JWT from identity | `customerToken()` / `adminToken()` - signed with the shared secret | everywhere |
| a service token | `jwt.serviceToken("payment-service")` | `BookingSecurityIT`, `IdentityIT` |

| We talk to a neighbour via... | In the test | Example |
|---|---|---|
| an event we publish | `publishedEvents(BookingCancelled.class)` - read our outbox | `BookingFlowIT`, `CatalogIT`, `PaymentFlowIT` |
| an HTTP client | a `@Primary` **fake** that really behaves, in memory | `FakeBookingService` (payment), `FakeIdentityService` (notification), `FakeServices` (assistant) |

Why fakes instead of mocks? A fake (hold seats → they are taken; pay → booking becomes CONFIRMED) keeps the test
reading like the real flow, and needs no `when(...).thenReturn(...)` per test.

### What the integration tests prove

| Service | Test | Guarantees |
|---|---|---|
| identity | `IdentityIT` | register → `UserRegistered` event → login → JWT verifiable by anyone → profile; internal lookup only with a service token; validation errors; brute-force limit per IP |
| catalog | `CatalogIT` | admin builds city → cinema → screen → movie → show; `ShowScheduled` published; overlap → 409; public browsing; internal API; cancel → `ShowCancelled`; https-only posters |
| booking | `BookingFlowIT` | hold, idempotency replay + key reuse, `PaymentFailed` keeps the hold, `PaymentSucceeded` confirms, `BookingConfirmed` published, cancel publishes `BookingCancelled` with refund; duplicates confirm once |
| booking | `SeatConcurrencyIT` | **40 threads** grab one seat at the same instant → exactly 1 winner; multi-seat holds are all-or-nothing |
| booking | `ShowCancellationIT`, `HoldExpiryIT`, `BookingSecurityIT` | full refunds on show cancel; expired holds free seats; cluster lock; who may call public / admin / internal APIs |
| payment | `PaymentFlowIT` | declined → `PaymentFailed`; UPI → `PaymentSucceeded` with the amount from booking-service (never from the browser); `BookingCancelled` → refund; `BookingConfirmationFailed` → compensation refund; expired hold / foreign booking refused |
| payment | `HostedPaymentIT` | Razorpay popup (forged vs genuine signature), signed / unsigned / duplicate webhooks, Stripe redirect + refresh, expired session - against a fake provider HTTP server |
| notification | `NotificationIT` | events from three services become inbox messages exactly once |
| assistant | `AssistantBookingIT`, `GuidedChatIT`, `McpServerIT`, `AiAdminIT`, `ChatMemoryIT` | AI prepares, human confirms (pays once); guided chat books with no LLM; MCP tools/resources/prompts and caller identity; RAG documents; memory in Postgres |

> **A real bug integration tests once found:** cancelling a show returned HTTP 500 - a JPA entity left the
> transaction and the controller touched a lazy association (`LazyInitializationException`, we run with
> `open-in-view=false`). Fix: services return DTOs built inside the transaction. Mocks would never have caught it.

## What we would add next

- **Consumer-driven contract tests** (Pact or Spring Cloud Contract): payment-service records "I call
  `GET /internal/v1/bookings/{id}/payable` and need `amount`, `status`, `holdExpiresAt`"; booking-service's build
  verifies it still provides that. Then teams can deploy independently without the full e2e run.
- Kafka integration test with a real broker (Testcontainers `KafkaContainer`) for the bridge itself.
- Load test of the seat race with k6 or Gatling against the gateway.
