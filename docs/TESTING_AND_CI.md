# Testing strategy and CI

## The test pyramid in this project

```
            ▲  few, slow, most realistic
            │   scripts/smoke-test.sh ............ whole running system over HTTP (incl. 20-way seat race)
            │   *IT  (Testcontainers) ........... whole Spring app + REAL Postgres, through MockMvc
            │   ArchitectureTest (ArchUnit) ..... module boundaries and layering rules
            │   *Test (JUnit + Mockito) ......... pure business logic, milliseconds each
            ▼  many, fast
```

| Kind | Run with | Needs | Examples |
|---|---|---|---|
| Unit | `./mvnw test` (Surefire, `*Test`) | nothing | `PricingEngineTest`, `BookingLifecycleTest`, `ScreenLayoutBuilderTest`, `JwtTokenServiceTest`, `PolicyRetrievalTest`, `BookKaroToolsTest`, `RazorpayGatewayTest`, `StripeGatewayTest`, `PaymentReconciliationJobTest` |
| Architecture | `./mvnw test` | nothing | `ArchitectureTest`, `MigrationNamingTest` |
| Integration | `./mvnw verify` (Failsafe, `*IT`) | Docker | `BookingFlowIT`, `SeatConcurrencyIT`, `ShowCancellationIT`, `HoldExpiryIT`, `SecurityIT`, `ChatMemoryIT` |
| Frontend | `npm test` (Vitest) | nothing | `seatSelection.test.js`, `format.test.js` |
| Smoke / E2E | `scripts/smoke-test.sh` | running stack | full API journey |

## How the integration tests work

- `TestcontainersConfig` starts **`pgvector/pgvector:pg17`** in Docker — the same image as production.
  `@ServiceConnection` wires the DataSource automatically; Flyway then creates every module's schema.
- `IntegrationTest` (base class) boots the **whole application** (`@SpringBootTest`) and calls it through
  the real security filters and controllers with **MockMvc**.
- `TestFixtures` creates data through the real use cases (so events and the outbox run too) with unique
  names — tests never depend on each other or on execution order, and they share one Spring context
  (and one container), which keeps the suite fast.
- Asynchronous results (saga steps via the outbox) are awaited with **Awaitility**, never `Thread.sleep`.

### What the integration tests prove

| Test | Guarantees |
|---|---|
| `BookingFlowIT` | hold → declined card keeps the hold → UPI pays → CONFIRMED via events → notifications → cancel → refund; idempotency replay and key-reuse rejection; ownership (404 for someone else's booking) |
| `SeatConcurrencyIT` | **40 threads** grab the same seat at the same instant → exactly 1 winner; multi-seat holds are all-or-nothing |
| `ShowCancellationIT` | admin cancels a show → every paid booking is cancelled and refunded **in full** |
| `HoldExpiryIT` | expired holds free the seats immediately, cannot be paid (`HOLD_EXPIRED`), sweeper marks them EXPIRED; the **cluster lock** lets only one instance run a job |
| `SecurityIT` | public vs authenticated vs admin endpoints, tampered JWT, validation error format, login brute-force limit |
| `ChatMemoryIT` | AI conversation memory is persisted, replaced and deleted in Postgres |
| `HostedPaymentIT` | Razorpay popup (forged vs genuine signature), signed/unsigned/duplicate webhooks, Stripe redirect + refresh, expired session, refund via provider API — against a fake provider HTTP server |

> **A real bug these tests found:** cancelling a show from the admin page returned HTTP 500.
> `CatalogAdminService.cancelShow` returned a JPA entity and the controller touched a lazy association
> after the transaction had closed (`LazyInitializationException` — we run with `open-in-view=false`).
> Fix: application services now return DTO views built **inside** the transaction. Unit tests with mocks
> would never have caught this — that's why integration tests against a real database matter.

## CI pipeline (`.github/workflows/ci.yml`)

```mermaid
flowchart LR
    P[push / PR touching bookkaro-platform] --> B[backend: mvn verify<br/>unit + ArchUnit + Testcontainers ITs]
    P --> F[frontend: npm ci, lint, test, build]
    P --> K[k8s: kustomize build overlays<br/>+ kubeconform schema validation]
    B --> I[images: docker build backend & frontend<br/>+ Trivy vulnerability scan]
    F --> I
    K --> I
```

- Runs on GitHub-hosted Ubuntu runners (Docker is available, so Testcontainers just works).
- Maven and npm caches + Docker layer cache (`type=gha`) keep runs fast.
- A newer push cancels the older run (`concurrency`).
- Test reports are uploaded as an artifact when something fails.
- **Dependabot** (`.github/dependabot.yml`) opens weekly PRs for Maven, npm, Docker base images and
  GitHub Actions; CI proves each update is safe.

Next steps you could add: publish images to GHCR on `main`, deploy to a staging environment, run the
smoke test against it, and make Trivy blocking (`exit-code: "1"`).
