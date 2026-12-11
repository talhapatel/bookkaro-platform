# CI/CD and testing - from `git push` to the live site

> **CI** (Continuous Integration): every push is built and tested automatically, so `main` is always green.
> **CD** (Continuous Delivery): every green `main` produces Docker images and tells the server to run them.
> File: `.github/workflows/ci.yml` (GitHub Actions). New to all this? [FILES_EXPLAINED.md](FILES_EXPLAINED.md).

## 1. The pipeline

```
push / pull request
 changes                                             scripts/ci-changes.sh: WHICH of the 8 images did this commit touch?
 │                                                   (everything below runs only for those)
 ├─ backend (one job per CHANGED service)           mvn -pl services/<svc> -am verify
 │     unit + ArchUnit + Testcontainers integration tests (real Postgres in Docker)
 ├─ frontend (only if frontend/ changed)            npm ci · lint · test · build
 ├─ k8s                                              kustomize build deploy/kubernetes/production | kubeconform; deploy/argocd/ checked
 └─ e2e  (only if a service or the gateway changed)  docker compose up (ALL services) + QUICK scripts/smoke-test.sh
        │
        ▼ all green
 images (one job per CHANGED image)                 docker build · Trivy vulnerability scan
        │ only on main
        ▼
 publish to GitHub Container Registry                amd64 + arm64: ghcr.io/<owner>/bookkaro-<name>:<short sha> and :main
        │
        ▼
 gitops                                              writes <short sha> for the CHANGED images only, commits "[skip ci]"
        │
        ▼  (on the server, not in CI)
 Argo CD sees the commit within 2 minutes and rolls the new images out
```

| Job | Why it exists | Key details |
|---|---|---|
| **changes** | a one-line frontend fix must not rebuild and **restart** six Java services | compares each image's files with the commit it was **last deployed from** (its `newTag`), so a pipeline cancelled by a newer push loses nothing. Shared backend code (`common`, `contracts`, `pom.xml`, `Dockerfile`) or `ci.yml` itself rebuilds all services; "Run workflow" by hand rebuilds everything |
| **backend** (one per changed service) | each service is tested on its own, in parallel - like separate teams' pipelines | `-am` also builds `common` + `contracts`; `fail-fast: false` so one red service does not hide the others; test reports uploaded on failure |
| **frontend** | broken UI never reaches main | ESLint (incl. React hooks rules), Vitest, production build |
| **k8s** | YAML mistakes are caught before a deploy | renders the server overlay, validates each object against the Kubernetes 1.33 schema |
| **e2e** | proves the services work **together** (gateway routes, data, login, tokens) | the same `docker compose up` students run, then a **quick** smoke test (~1 min). The full story (hold, pay, race, refund, AI) is `scripts/smoke-test.sh --full`, run by hand. Prints logs on failure |
| **images** (one per changed image) | the deployable artifact = a Docker image per component | one Dockerfile with `SERVICE` build arg for all services; layer cache in GitHub (`type=gha`); Trivy scan |
| **publish** (steps in images) | CD: `main` always has fresh images | built for Intel/AMD **and** ARM (the Oracle server); `GITHUB_TOKEN` (`packages: write`) - no secret to create |
| **gitops** | tells the server which version to run, without logging in to it | edits only the changed images' `newTag:` lines, commits `deploy: oracle -> <sha> (booking-service, frontend) [skip ci]` |

Other settings worth knowing:
- `concurrency` cancels an older run when you push again to the same branch.
- `paths-ignore: docs/**, **.md` - changing documentation does not rebuild everything.
- `permissions: contents: read` by default (least privilege); only the images job may write packages.

## 2. The tests: what each kind proves

### The test pyramid for microservices

```
            ▲  few, slow, most realistic
            │   e2e: scripts/smoke-test.sh ..... ALL services in Docker, through the gateway (--full adds a 20-way seat race)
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
| End-to-end | `scripts/smoke-test.sh` (quick in CI) / `--full` by hand | running system (`docker compose up -d --build`) | browse → hold → declined card → UPI → CONFIRMED → race → cancel → refund → notifications → AI |

One service only: `./mvnw -pl services/payment-service -am verify`.

### How a service is tested on its own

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

#### What the integration tests prove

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

### What we would add next

- **Consumer-driven contract tests** (Pact or Spring Cloud Contract): payment-service records "I call
  `GET /internal/v1/bookings/{id}/payable` and need `amount`, `status`, `holdExpiresAt`"; booking-service's build
  verifies it still provides that. Then teams can deploy independently without the full e2e run.
- Kafka integration test with a real broker (Testcontainers `KafkaContainer`) for the bridge itself.
- Load test of the seat race with k6 or Gatling against the gateway.

## 3. Tags: why `:<sha>` AND `:main`

- `:1a2b3c4` (commit SHA) - **immutable**: exactly this code forever. The server always runs a SHA, so every
  deployment is reproducible and a rollback is "run the previous SHA".
- `:main` - **moving**: always the newest green build. Handy to try an image by hand.

## 4. How the images reach the server (GitOps)

Job `gitops` writes the new SHA into `deploy/kubernetes/production/kustomization.yaml` and commits it. Argo CD, running on the
server, pulls Git, sees the new tags and rolls them out. CI never logs in to the server; rollback is `git revert` of
that commit. The 8 packages must be **public** on GitHub (profile → Packages → package → Settings → Change
visibility) so the server can download them. Full guide: [PRODUCTION_DEPLOY.md](PRODUCTION_DEPLOY.md#4-gitops-with-argo-cd).

The app's footer shows **Live version abc1234 · deployed … ago**: the commit the **frontend** image was built from
and when its container started. Since only changed images are redeployed, a backend-only change does not move the
footer: check `deploy/kubernetes/production/kustomization.yaml` (each image's `newTag`) or the "deploy: oracle -> …" commit.

## 5. Protecting `main`

GitHub → Settings → Branches → add a rule for `main`: require a pull request, require the status checks
(`Backend booking-service`, ..., `Frontend (React)`, `Kubernetes manifests`, `End-to-end (all services)`) and
block force-pushes. Now nothing reaches `main` without passing everything.

## 6. The free public demo

The demo server runs the published images on k3s, deployed by Argo CD from `deploy/kubernetes/production`. Updating it = push
to `main`; CI pins the new images and Argo CD rolls them out. See [PRODUCTION_DEPLOY.md](PRODUCTION_DEPLOY.md).

## 7. Next steps (how real teams continue)

| Step | Tooling | Idea |
|---|---|---|
| Environments | overlays `staging`, `prod` | promote the SAME image SHA from staging to prod after checks |
| Safer releases | Argo Rollouts, Gateway API traffic weights | canary: 10% of traffic to the new version, watch metrics, then 100% |
| Build only what changed | `paths` filters per service / Nx / Bazel | in a big monorepo, don't rebuild 6 services for a one-line change |
| Block on vulnerabilities | Trivy `exit-code: "1"` | fail the build on fixable HIGH/CRITICAL CVEs |
| Supply-chain security | SBOM + image signing (cosign) | prove which source an image came from |

## 8. Interview answer

*"Each service has its own CI job: unit, architecture and Testcontainers integration tests. An end-to-end job
starts the whole system with Docker Compose and runs a smoke test through the gateway. Green main builds one
multi-arch image per service, scans it with Trivy, pushes it to GHCR tagged with the commit SHA, and commits that SHA
to the deployment overlay. Argo CD on the cluster pulls it, so CI has no server credentials and rollback is a git
revert. Next: staging/prod overlays and canary releases."*
