# CI/CD: from `git push` to the live site

- **CI** (Continuous Integration): every push is tested automatically.
- **CD** (Continuous Delivery): every green push on `main` is built into images and goes live.

File: `.github/workflows/ci.yml` (GitHub Actions).

## 1. The pipeline

```mermaid
flowchart TD
  P["git push to main"] --> C["1. What changed?<br/>backend / frontend"]
  C --> BT["2. Backend tests<br/>mvn verify"]
  C --> FT["3. Frontend tests<br/>lint, test, build"]
  C --> K8["4. Check Kubernetes files"]
  BT --> BI["5. Backend images<br/>7 images, amd64 + arm64"]
  K8 --> BI
  FT --> FI["5. Frontend image"]
  K8 --> FI
  BI --> D["6. Deploy<br/>commit new tag to Git"]
  FI --> D
  D -.-> A["Argo CD on the server<br/>rolls out (within 2 min)"]
```

| Job | Why |
|---|---|
| **What changed?** | a frontend change doesn't rebuild the Java services, and the other way round |
| **Backend tests** | broken Java never ships. One job for all services, so Maven downloads once (cached) |
| **Frontend tests** | broken UI never ships |
| **Check Kubernetes files** | a YAML typo fails here, not on the server |
| **Images** | puts the **tested** jar into an image and pushes it to GHCR, for Intel and ARM (the server is ARM) |
| **Deploy** | writes the commit id into `deploy/kubernetes/production/kustomization.yaml` and commits `deploy: <sha> [skip ci]` |

Good to know:

- Pull requests stop after the tests (no images, no deploy).
- Changing only `docs/` or `.md` files doesn't run the pipeline.
- A new push cancels the older run.
- **Run workflow** button (manual) builds and deploys everything.

## 2. Image tags

Each image gets two tags: `ghcr.io/talhapatel/bookkaro-<name>:<commit sha>` and `:main`.
The server always runs a commit sha, so you know exactly which code runs, and rollback is "run the previous sha".

## 3. Rollback

```bash
git pull
git log --oneline -5                 # find "deploy: <sha> [skip ci]"
git revert --no-edit <that commit>
git push                             # Argo CD puts the previous version back
```

## 4. The tests

```mermaid
flowchart BT
  U["Unit tests<br/>many, milliseconds"] --> A["Architecture tests (ArchUnit)<br/>layers are respected"]
  A --> I["Integration tests (*IT)<br/>one service + real Postgres"]
```

| Kind | Command | Needs | Examples |
|---|---|---|---|
| Unit | `./mvnw test` | nothing | `PricingEngineTest`, `BestSeatFinderTest`, `PolicyRetrievalTest` |
| Architecture | `./mvnw test` | nothing | `ArchitectureTest` in each service |
| Integration | `./mvnw verify` | Docker | `BookingFlowIT`, `SeatConcurrencyIT`, `PaymentFlowIT`, `AssistantBookingIT` |
| Frontend | `npm test` | nothing | `seatSelection.test.js` |

One service only: `./mvnw -pl services/payment-service -am verify`

**How a service is tested alone:** each integration test starts that one service with a real Postgres in Docker
(Testcontainers). Other services are not running:

- events from others are sent in directly, e.g. `receive(new PaymentSucceeded(...))`
- HTTP calls to others go to small **fakes** that behave like the real service, in memory

| Test | What it proves |
|---|---|
| `SeatConcurrencyIT` | 40 threads grab one seat at once: exactly 1 wins |
| `BookingFlowIT` | hold → pay → confirmed; a duplicate event confirms only once |
| `PaymentFlowIT` | declined card, UPI success, refunds, automatic refund when the hold expired |
| `AssistantBookingIT` | the AI prepares, the human confirms, a double click pays once |
| `McpServerIT` | MCP tools work over real JSON-RPC |

## 5. Protect `main` (optional)

GitHub → Settings → Branches → rule for `main`: require a pull request, require the checks `Backend tests`,
`Frontend tests`, `Check Kubernetes files`, and block force-pushes.

## 6. One-line interview answer

*"Each push tests the backend, frontend and Kubernetes files. On main it builds multi-arch images of only what
changed, pushes them to GHCR tagged with the commit sha, and commits that sha to the deploy folder. Argo CD on the
server pulls it, so CI has no server password and rollback is a git revert."*
