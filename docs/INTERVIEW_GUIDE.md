# Interview guide

For a deployment presentation, use the [10-minute walkthrough, file map and diagrams](DEPLOYMENT_WALKTHROUGH.md).

For each topic, say: **what** → **why** → **where in the code** → **the trade-off**. The trade-off is what makes
an answer senior.

## 1. The 2-minute pitch

> "BookKaro is a BookMyShow-style ticket app. The backend is six Spring Boot microservices: identity, catalog,
> booking, payment, notification and an AI assistant. Each has its own Postgres database, behind a Spring Cloud
> Gateway.
>
> The hardest part is booking: many people clicking the same seat. One conditional SQL UPDATE makes sure only one
> wins, and seats are held for 8 minutes while the customer pays.
>
> Booking and payment are separate, so there's no shared transaction. They run a saga over Kafka: PaymentSucceeded
> confirms the seats, and if the hold expired, payment refunds automatically. An outbox makes sure events are never
> lost, and consumers ignore duplicates.
>
> The AI assistant uses Spring AI with tools and RAG. It can find shows and hold seats, but money only moves after
> the customer clicks Confirm.
>
> It runs on Kubernetes on a free Oracle server. CI tests and builds images; Argo CD deploys from Git; passwords
> are supplied through Kubernetes Secrets."

**30 seconds:** *six Spring Boot microservices, database per service, Kafka saga with outbox, safe seat holds,
Spring AI agent with human confirmation, Kubernetes with GitOps.*

## 2. Questions and short answers

### Architecture ([ARCHITECTURE.md](ARCHITECTURE.md))

| Question | Answer |
|---|---|
| How did you choose the services? | By business area, each owning its data. Different load too: catalog is read-heavy, booking is write-heavy. |
| Why not one shared database? | A schema change would break other services and they couldn't deploy alone. Cost: no joins across services, so we use events. |
| Monolith or microservices first? | Modular monolith first, split when boundaries are proven. That's what we did. |
| Sync or async? | Events by default. HTTP only when I need the answer now (payment asks the amount), with timeout and circuit breaker. |
| Why no Eureka? | Kubernetes DNS already finds services and only sends traffic to ready pods. |
| What does the gateway do? | One entry point: routes by URL, checks the JWT, rate limit in Redis, request id. `/internal` is never public. |
| Security between services? | Users get a JWT that every service checks itself. `/internal` needs a short-lived service token. |
| What if booking is down? | Browsing still works. Payment fails fast (circuit breaker). Events wait in Kafka. |

### Data consistency

| Question | Answer |
|---|---|
| How do you stop double booking? | `UPDATE show_seat SET status='HELD' WHERE id IN (...) AND status='AVAILABLE'`, then check the row count. The database lets one win; the other gets 409. Tested with 40 threads. |
| Explain the saga | hold → pay → `PaymentSucceeded` → confirm → `BookingConfirmed` → ticket. If the hold expired: `BookingConfirmationFailed` → refund. |
| Save to DB and send to Kafka safely? | Outbox: the event row is saved in the same transaction; a job sends it to Kafka. |
| Exactly once? | Kafka is at-least-once; consumers remember handled event ids, so it is effectively once. |
| Kafka ordering? | Key = `booking-<id>`, so one booking's events go to one partition, in order. |

### Spring Boot / Java

| Question | Answer |
|---|---|
| Why records? | short, can't be changed, safe to share |
| Remote calls in a transaction? | Never. Save, call outside the transaction, save the result. |
| `open-in-view=false`? | DTOs are built inside the transaction; avoids lazy-loading surprises (it found a real bug) |
| Virtual threads? | On: cheap waiting for DB, HTTP and slow AI calls |
| How do you test? | unit → ArchUnit → Testcontainers per service with fakes for neighbours |

### AI ([AI.md](AI.md))

| Question | Answer |
|---|---|
| How does the AI book safely? | Tools only prepare (hold seats, quote refund). Money moves in plain Java after the customer clicks Confirm. |
| What is RAG? | Find the right policy section and put it in the prompt, so the answer comes from our rules. We store each section's embedding in Postgres with pgvector and search by cosine distance; keyword search is the fallback when no embedding model is available. The model calls a `searchPolicies` tool only for policy questions. |
| Where are the prompts? | In `prompts/*.txt` with `{placeholders}`, filled by `PromptTemplates`. Change wording without changing Java. |
| Slow model? | 60 s timeout, then a smaller model, then a clear "AI isn't responding" message |
| What is MCP? | A standard way to offer our tools to any AI app. Same tools as the chat. |

### DevOps ([DEPLOY.md](DEPLOY.md), [CI_CD.md](CI_CD.md))

| Question | Answer |
|---|---|
| How is it deployed? | One image per service, Kubernetes Deployment + Service each, one Kustomize directory. Argo CD syncs from Git. |
| CI/CD? | CI tests and publishes ARM64 images. CD pins the tested commit in Git and Argo CD deploys it. |
| Liveness vs readiness? | Liveness fails → restart. Readiness fails → no traffic. |
| Secrets? | The VM operator creates Kubernetes Secrets. Pods read them as environment variables. |
| Zero downtime? | Rolling update: the old pod serves until the new one is ready. |

## 3. "Design BookMyShow" in 45 minutes

1. **Requirements:** browse, seat map, hold and pay, ticket, cancel. No double booking. Big spikes on release day.
2. **Numbers:** reads ≫ writes (about 100:1), so cache the catalog.
3. **Services and data:** the six services, one database each.
4. **Seat booking:** hold with a timer using one atomic UPDATE; at huge scale shard by show, add a waiting room.
5. **Payment:** saga, outbox, webhooks + reconciliation, refunds.
6. **Scale:** CDN, Redis cache, read replicas, autoscaling, Kafka partitions, rate limits.
7. **Trade-offs:** choreography vs orchestrator, eventual consistency, cost of microservices.

## 4. STAR stories

**Double booking**
- *Situation:* two customers can click the same seat at the same moment.
- *Task:* one winner, even with many pods.
- *Action:* one conditional UPDATE + row count check; a 40-thread test.
- *Result:* exactly one wins, others get 409, no locks to manage.

**Production outage**
- *Situation:* the live server froze, then pods kept crash-looping.
- *Task:* bring it back and stop it happening again.
- *Action:* found too little memory and CPU; resized, lowered CPU requests, longer startup probe, deploy only what changed.
- *Result:* stable server, smaller deploys, a runbook and uptime check.

**Splitting the monolith**
- *Situation:* the slow AI could hurt booking.
- *Task:* split into services without breaking anything.
- *Action:* boundaries already existed; moved modules into services, added gateway, internal APIs, Kafka, per-service tests.
- *Result:* six services that deploy alone; the AI is isolated.

## 5. Numbers to remember

6 services · 6 databases · 4 Kafka topics × 3 partitions · hold 8 min · 40 threads → 1 winner ·
AI timeout 60 s · JWT 12 h, service token 10 min · circuit breaker opens 20 s · 8 images

---

## 6. Live demo: "from git push to live" in 10 minutes

**The day before:** site is up (`curl -s https://bookkaro-talha.duckdns.org/gateway/health`), last CI run is green,
`ssh` to the server works. Keep a recent green CI run open as a backup.

**Tabs to open:** live site (scroll to the footer "Live version ..."), GitHub Actions, slides, Terminal, and a
Terminal with SSH to the server.

| Time | Do | Say |
|---|---|---|
| 0:00 | Show the system picture | "Browser → HTTPS → gateway → the right service → its own database. Services talk through Kafka." |
| 1:00 | Make a small change and push (below) | "That's all I do. No server login." |
| 2:00 | Actions → **What changed?** | "Only the frontend changed, so the Java services aren't rebuilt." |
| 3:00 | Pipeline slide | "Tests → image for Intel and ARM → GHCR → CI commits the new version." |
| 4:00 | Secrets slide | "Kubernetes Secrets supply passwords at runtime." |
| ~6:30 | Show the bot commit `deploy: <sha>`; ask Argo CD to check now | "Argo CD checks Git every 2 minutes; I'm just asking it to look now." |
| ~7:30 | Refresh the site | "New heading, and the footer shows my commit id. It's live." |
| 8:00 | Rollback slide | "To undo: revert the deploy commit." |
| 9:00 | Questions | |

**The change (on your Mac):**

```bash
git pull
sed -i '' 's/Movies in {city}/Now showing in {city}/' frontend/src/features/movies/HomePage.jsx
git commit -am "Home page heading"
git push
git log --oneline -1      # this id will show in the footer
```

**Make Argo CD check now (on the server):**

```bash
kubectl -n argocd annotate application bookkaro argocd.argoproj.io/refresh=normal --overwrite
kubectl -n bookkaro rollout status deploy/frontend
```

**After the demo:** `git revert --no-edit <your commit> && git push`

| If on stage... | Do |
|---|---|
| CI is slow | keep talking, show the backup run |
| a job is red | "This is why CI exists: it stopped a broken change." Show the backup run. |
| site still old | ask Argo CD to check now; `kubectl -n argocd get applications` |
| site is down | run it locally with `docker compose up -d` |
