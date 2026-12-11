# Architecture: business boundaries, data and flows

> Read this after [START_HERE.md](START_HERE.md). The building blocks (gateway, service discovery, Kafka, circuit breakers...)
> are explained in [MICROSERVICES.md](MICROSERVICES.md). This page answers: **what are the services, why are they cut
> this way, what data does each own, and how do they work together?**

## 0. High-level design (HLD) - the whole system in one picture

![BookKaro high-level architecture](images/hld.svg)

### Follow one click: "book seat F7"

| # | Box | What it does | Simple analogy |
|---|---|---|---|
| 1 | **Browser** | The React app sends `POST https://bookkaro-talha.duckdns.org/api/v1/bookings` | You post a letter |
| - | **DNS (DuckDNS)** | Turns the name `bookkaro-talha.duckdns.org` into the server's IP address | The address book |
| 2 | **Ingress (Traefik)** | The **front door of the server**. Ends HTTPS (padlock, certificate from cert-manager), checks the domain, passes the request inside the cluster | Building reception |
| 3 | **API gateway (Spring Cloud Gateway)** | The **receptionist for the app**. Rejects forged/expired tokens, reads the path `/api/v1/bookings` and sends it to booking-service; rate limit per visitor (Redis) and a request id | Reception sends you to the right office |
| 4 | **Microservice** (booking-service) | Business logic: checks the JWT, holds the seat. Finds other services by name (`http://catalog-service`) through Kubernetes DNS | The office that does the work |
| 5 | **Data** | Writes to its **own** database `booking_db`, then publishes a `booking-events` message on Kafka. Payment and notification react to it later. Redis is the fast cache | The office's own filing cabinet + a notice board |

### "Gateway first or ingress first?"

**Ingress first, then the gateway.** They sound similar but have different jobs:

- **Ingress** = the *server's* door. Kubernetes-level: one domain, HTTPS certificate, "let traffic into the cluster". It
  knows nothing about bookings or payments.
- **API gateway** = the *application's* router. It knows the business URLs (`/api/v1/auth`, `/api/v1/bookings`, ...)
  and which service owns each.

On your laptop there is **no ingress**: `docker compose` publishes the gateway directly on `http://localhost:3000`, so
the path is just `browser → gateway → service → DB`. On the Oracle server the ingress is added in front for HTTPS.
The **Cloudflare tunnel** is a backup door that skips the ingress and goes straight to the gateway.

### How new code reaches that picture (delivery)

```mermaid
flowchart LR
  DEV["💻 Your Mac<br/>code + docker compose"] -->|"git push"| GH["GitHub<br/>repository"]
  GH --> CI["GitHub Actions (CI)<br/>tests → build 8 images"]
  CI -->|"push images"| REG[("GHCR<br/>image warehouse")]
  CI -->|"commit new version<br/>deploy/kubernetes/production"| GH
  subgraph VM["Oracle VM · k3s"]
    ARGO["Argo CD"] -->|"apply"| APP["BookKaro pods"]
    BAO["OpenBao<br/>(passwords)"] --> ESO["External Secrets"] -->|"Secret"| APP
  end
  ARGO -->|"reads every 2 min"| GH
  APP -->|"pull images"| REG
```

The platform tools in the bottom strip of the HLD (Argo CD, OpenBao, cert-manager, backups) are **not in the request
path** - they deploy, hold passwords, renew certificates and save data. Monitoring (Grafana Cloud) and the uptime
check sit **outside** the server on purpose: they must keep working when it dies. Step-by-step deploy guide:
[bookkaro-deploy-handbook.html](bookkaro-deploy-handbook.html).

> **How would a big company run this?** Same boxes, but many copies across 3 data centres, a CDN and firewall in
> front, replicated databases and a second region for disasters: [PRODUCTION_EXPLAINED.md](PRODUCTION_EXPLAINED.md).

## 1. The big picture (zoomed in: services and data, local view)

```
                         ┌──────────────────────── your browser ────────────────────────┐
                         │  React app (frontend)                                         │
                         └───────────────┬──────────────────────────────────────────────┘
                                         │  http://localhost:3000   (one origin, no CORS)
                         ┌───────────────▼──────────────┐
                         │  API GATEWAY (Spring Cloud)   │  routes by URL prefix, JWT check, rate limit, request id
                         └──┬────┬────┬────┬────┬────┬──┘
          /auth /users      │    │    │    │    │    │   /assistant /mcp /admin/ai
                  ┌─────────▼┐ ┌─▼────────┐ ┌▼─────────┐ ┌▼─────────┐ ┌▼────────────┐ ┌▼───────────┐
                  │ identity │ │ catalog  │ │ booking  │ │ payment  │ │notification │ │ assistant  │
                  │  :8081   │ │  :8082   │ │  :8083   │ │  :8084   │ │   :8085     │ │  :8086     │
                  └────┬─────┘ └────┬─────┘ └────┬─────┘ └────┬─────┘ └──────┬──────┘ └─────┬──────┘
                       │ own DB     │ own DB     │ own DB     │ own DB       │ own DB       │ own DB (+pgvector)
                  identity_db  catalog_db  booking_db  payment_db  notification_db  assistant_db
                                      (six databases on one Postgres server)

     ════════════════════════════  Kafka: identity-events · catalog-events · booking-events · payment-events  ═══
     Redis: cache (catalog) + rate-limit counters                     LLM: Ollama / Groq / Gemini (assistant only)
```

Two ways services talk (and only these two):

| Style | When | Example in BookKaro |
|---|---|---|
| **Ask** - synchronous HTTP to `/internal/...` | I need an answer **now** to continue | payment asks booking "how much is booking 42?" before charging |
| **Tell** - asynchronous Kafka event | something happened; whoever cares may react | payment says `PaymentSucceeded`; booking confirms, notification sends a ticket |

Rule of thumb: **prefer events**. Every synchronous call is a runtime dependency: if booking-service is down, payment
cannot charge. Events keep services working even when others are down (Kafka keeps the message).

## 2. Why these six services? (business boundaries)

We cut services along **business capabilities** - things the business would name, each with its own vocabulary and
its own data - not along technical layers ("a database service", "a validation service" would be wrong). In
Domain-Driven Design this is a **bounded context**.

| Service | Business capability | Owns (source of truth) | Why it is separate |
|---|---|---|---|
| **identity** | "Who are you?" | users, passwords, roles | Security-critical, small, changes rarely. Every other service only needs the JWT it issues. |
| **catalog** | "What is on, where, when?" | cities, cinemas, screens, seat layouts, movies, show schedule | **Read-heavy** (browsing). Cached and scaled differently from booking. Edited by admins. |
| **booking** | "Which seats are yours?" | seat inventory per show, holds, bookings, prices, coupons, refund rules | The **hard, write-heavy** core: concurrency, holds that expire. Needs strong consistency inside its own DB. |
| **payment** | "Did the money move?" | payments, provider references, refunds | Talks to external providers (Razorpay, Stripe), compliance (PCI), different release rhythm. |
| **notification** | "Tell the customer" | inbox messages | Pure consumer of events; may be slow or down without hurting bookings. |
| **assistant** | "Help me in plain English" | chat memory, pending confirmations, RAG documents | Very different tech (LLMs), heavy and unpredictable load, experimental. Must not destabilise booking. |

### Same word, different meaning (why boundaries matter)

The word **"seat"** shows why one shared model would be a mess:

- In **catalog**, a seat is *furniture*: row F, number 7, PRIME, in Audi 1. It exists once.
- In **booking**, a seat is *inventory for one show*: F7 at the 8:30 PM show of RRR, `HELD` until 20:42 by booking 981.

Same for **"show"**: catalog cares about the schedule (start, end, screen, prices); booking only needs a snapshot
(movie title, venue, time) to print on a ticket. Each service keeps its OWN model of the concept. That is not
duplication - it is two different things that share a name.

### What a service never does

- read or write another service's database (not even "just a quick join")
- import another service's classes (Maven makes it impossible: services do not depend on each other)
- call another service's public API meant for browsers - service-to-service calls go to `/internal/**`

## 3. Data: one database per service

Every service has its own database (`identity_db`, `catalog_db`, ...). Locally they share one Postgres **server** to
save memory; in production each would typically get its own server or managed instance (RDS, Cloud SQL).

Every database also has the same three **platform** tables, shipped in the `common` library:

| Table | Pattern | Why |
|---|---|---|
| `platform.outbox_event` | Transactional outbox | events are saved in the SAME transaction as the business change, then sent to Kafka |
| `platform.processed_event` | Idempotent consumer | remembers which events this service already handled (Kafka may deliver twice) |
| `platform.idempotency_record` | Idempotency key | a retried "create booking" / "pay" request returns the first result instead of acting twice |

### Schema per service

**identity_db** - `identity.app_user` (id, name, email *unique*, phone, password_hash (BCrypt), role, preferred_city)

**catalog_db**
```
city 1──* venue 1──* screen 1──* seat (row_label, seat_number, grid_column, category)
movie 1──* movie_language, movie_genre        (+ poster_url, rating, votes)
show (movie_id, screen_id, start_time, end_time, language, format, status) 1──* show_price (category, price)
```
Foreign keys are fine **inside** a service.

**booking_db**
```
show_info   (show_id PK, movie_title, venue_name, city, screen_name, start_time, cancelled)   <- copy from catalog-events
show_seat   (id, show_id, seat_id, row_label, seat_number, category, price, status, booking_id, hold_expires_at)
booking     (id, booking_ref, user_id, show_id, status, totals..., coupon_code, hold_expires_at, payment_id, version)
booking_seat(booking_id FK, show_seat_id, label, category, price)
coupon      (code PK, type, discount_value, max_discount, min_order_amount, valid_until)
```
`show_info` and `show_seat` are **projections**: booking-service builds them from catalog's `ShowScheduled` events
(pattern: *event-carried state transfer*). So booking can show a seat map and print a ticket even if catalog is down.
`user_id` and `show_id` are plain numbers - **references by value**, no foreign key to another database.

**payment_db** - `payment.payment` (id, booking_id, user_id, amount, method, status, gateway, provider_order_id,
provider_reference, failure_reason, refunded_amount, version)

**notification_db** - `notification.notification` (id, user_id, type, title, body, created_at, read_at)

**assistant_db** - `assistant.chat_message` (conversation memory), `assistant.pending_action` (what the AI prepared,
waiting for the human to confirm), `assistant.policy_document` (admin-uploaded RAG documents) and, when embeddings are on, `assistant.policy_chunk` (text + pgvector embedding).

### The price of separate databases (and how we pay it)

| Problem | Solution used here |
|---|---|
| No JOIN across services | keep a local copy of what you need from events (booking's `show_info`) |
| No transaction across services | **saga**: a chain of local transactions + compensating actions |
| Data is briefly out of date | accept **eventual consistency** (the UI shows "confirming..." for half a second) |
| Duplicate / out-of-order messages | idempotent consumers + Kafka message key = aggregate id (keeps per-booking order) |

## 4. How the services work together

### Booking a ticket (choreographed saga)

```
customer      gateway        booking-service              payment-service             notification-service
   │  POST /bookings  │──────────►│ hold seats (atomic UPDATE)  │                              │
   │◄──── 201 HELD ───│           │ status PENDING_PAYMENT      │                              │
   │  POST /payments  │─────────────────────────────────────────►│ GET /internal/.../payable ──►│(booking)
   │                  │           │◄──────────────── HTTP ───────│ amount? still held?          │
   │                  │           │                              │ charge card / UPI            │
   │◄── SUCCEEDED ────│           │                              │ outbox: PaymentSucceeded ──► Kafka
   │                  │           │◄═══════ payment-events ══════│                              │
   │                  │           │ confirm seats -> CONFIRMED   │                              │
   │                  │           │ outbox: BookingConfirmed ════════════════ booking-events ══►│ e-ticket in inbox
```

**What if it goes wrong?**

- *Card declined* -> `PaymentFailed` -> booking keeps the hold (try UPI), notification tells the customer.
- *Hold expired while paying* -> booking cannot confirm -> publishes `BookingConfirmationFailed` ->
  payment-service **refunds** automatically (the *compensating transaction*).
- *Customer cancels* -> booking computes the refund (rules live in booking) -> `BookingCancelled(refundAmount)` ->
  payment refunds -> `PaymentRefunded` -> notification.
- *Cinema cancels a show* -> catalog publishes `ShowCancelled` -> booking cancels every booking with a full refund
  -> payment refunds each one.

Nobody orchestrates this; each service reacts to events. That is **choreography**. The alternative, an
**orchestrator** (one "booking saga" service that tells everyone what to do, e.g. with Temporal or Camunda), is easier
to follow when a flow has many steps - see [MICROSERVICES.md](MICROSERVICES.md#saga-choreography-vs-orchestration).

### Showing a seat map - no service call at all

The seat map is served by booking-service from its own `show_seat` table. Catalog announced the show earlier with
`ShowScheduled` (seat layout + prices inside the event). Catalog can be down and customers can still book.

### The AI assistant books a ticket

```
customer: "book 2 seats for RRR tomorrow evening"
assistant-service ──► catalog-service   /internal/v1/catalog/shows?...       find the show
                  ──► booking-service   /internal/v1/bookings/hold-best-seats  HOLD the best 2 seats
                  ◄── "B7, B8 held for 8 min, Rs 910" -> shows a Confirm card (PendingAction in assistant_db)
customer clicks Confirm
assistant-service ──► payment-service   /internal/v1/payments/sandbox-card    pay
                       ... the normal saga confirms the booking via Kafka ...
```

The assistant owns no movies, seats or money. It is a **client** of the other services, like the web UI - which is why
it can be built, scaled and even switched off independently.

## 5. Where to look in the code

| You want to see... | Open |
|---|---|
| a service's public contract | `backend/contracts/.../contracts/<service>/` |
| the gateway's routing table | `gateway/default.conf.template` |
| the saga | `booking/service/BookingService.confirmPaid`, `booking/event/PaymentEventsListener`, `payment/event/RefundListener` |
| the projection | `booking/event/ShowInventoryProjector` |
| service-to-service HTTP | `common/client/ServiceClient`, `contracts/booking/BookingClient`, `payment/config/ClientsConfig` |
| outbox + Kafka | `common/event/outbox/*`, `common/event/KafkaEventTransport`, `KafkaEventBridge` |

Next: [MICROSERVICES.md](MICROSERVICES.md) - every building block, why we added it and how.
