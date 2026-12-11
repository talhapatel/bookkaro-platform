# Architecture

What the services are, what data each one owns, and how they work together.

## 1. One request, step by step

```mermaid
flowchart LR
  B["1. Browser"] --> D["2. DuckDNS<br/>name to IP"]
  D --> I["3. Ingress (Traefik)<br/>HTTPS"]
  I --> G["4. API Gateway<br/>login check, routing"]
  G --> S["5. booking-service<br/>does the work"]
  S --> DB[("6. booking_db")]
  S -.->|event| K{{"Kafka"}}
```

| Step | Box | Job |
|---|---|---|
| 1 | Browser | the React app calls `POST /api/v1/bookings` |
| 2 | DuckDNS | turns `bookkaro-talha.duckdns.org` into the server's IP |
| 3 | Ingress (Traefik) | the **server's** front door: HTTPS certificate, lets traffic into Kubernetes |
| 4 | API Gateway (Spring Cloud Gateway) | the **app's** front door: rejects bad tokens, rate limit, sends `/api/v1/bookings` to booking-service |
| 5 | booking-service | business logic: holds the seats |
| 6 | Database + Kafka | saves to its **own** database, then tells other services with an event |

**Ingress vs gateway:** the ingress knows domains and HTTPS. The gateway knows our API URLs and which service owns
each one. On your laptop there is no ingress; the gateway is on http://localhost:3000.

## 2. The six services

| Service | Port | Job | Owns (its own database) |
|---|---|---|---|
| **identity** | 8081 | login, issues the JWT | users, passwords, roles |
| **catalog** | 8082 | movies, cinemas, show times | cities, venues, screens, seats, movies, shows |
| **booking** | 8083 | seat holds and bookings | seat inventory per show, bookings, coupons |
| **payment** | 8084 | take money, refund | payments, refunds |
| **notification** | 8085 | inbox and live updates | notifications |
| **assistant** | 8086 | AI chat | chat memory, pending AI actions, uploaded documents |

Plus **gateway-service** (routing) and **frontend** (the React files).

**Why split this way?** Each service is one business area with its own data and its own load. Catalog is read a
lot and cached. Booking is the hard part (many people, same seat). The AI is slow and heavy, so it is kept away from
booking.

**Rules every service follows:**

- never read another service's database
- never import another service's classes (Maven doesn't allow it)
- service-to-service calls go to `/internal/...`, which the gateway never exposes

## 3. How services talk: "ask" and "tell"

| Style | When | Example |
|---|---|---|
| **Ask**: HTTP call to `/internal/...` | I need an answer now | payment asks booking "how much is booking 42?" |
| **Tell**: Kafka event | something happened; whoever cares reacts | payment says `PaymentSucceeded`; booking confirms |

Prefer **tell**. If booking is down, its events wait in Kafka and are processed when it comes back.

### The events

| Event | From | Who reacts |
|---|---|---|
| `UserRegistered` | identity | notification: welcome message |
| `ShowScheduled` | catalog | booking: makes its own copy of the show and seats |
| `ShowCancelled` | catalog | booking: cancels all its bookings with full refund |
| `PaymentSucceeded` | payment | booking: confirms seats |
| `PaymentFailed` | payment | booking keeps the hold; notification tells the customer |
| `PaymentRefunded` | payment | notification |
| `BookingConfirmed` | booking | notification: e-ticket |
| `BookingCancelled` | booking | payment: refund; notification |
| `BookingConfirmationFailed` | booking | payment: refund (the hold had expired) |

Topics: `identity-events`, `catalog-events`, `booking-events`, `payment-events` (3 partitions each).
Message key = `booking-<id>`, so all events of one booking stay in order.

## 4. Booking a ticket (the saga)

There is no database transaction across services. Instead each service does its own step and publishes an event.
This chain is a **saga**. Nobody is in charge; each service reacts (**choreography**).

```mermaid
sequenceDiagram
  actor C as Customer
  participant B as booking
  participant P as payment
  participant N as notification
  C->>B: hold seats F7, F8
  B-->>C: HELD for 8 minutes
  C->>P: pay
  P->>B: ask: amount? still held?
  P->>P: charge card
  P--)B: PaymentSucceeded (Kafka)
  B->>B: seats CONFIRMED
  B--)N: BookingConfirmed (Kafka)
  N-->>C: e-ticket + live toast
```

**When it goes wrong:**

- card declined → `PaymentFailed` → seats stay held, customer can try UPI
- hold expired while paying → `BookingConfirmationFailed` → payment refunds automatically (compensation)
- customer cancels → booking works out the refund → `BookingCancelled` → payment refunds
- cinema cancels a show → `ShowCancelled` → every booking cancelled and refunded

## 5. The safety tricks

| Problem | Fix | Where |
|---|---|---|
| Two people click the same seat at the same moment | one SQL `UPDATE ... WHERE status='AVAILABLE'`; the database lets only one win, the other gets 409 | `SeatConcurrencyIT` tests 40 threads |
| Saved to DB but Kafka send failed | **outbox**: the event is saved in the same transaction, a job sends it to Kafka later | `common/event/outbox` |
| Kafka delivers the same event twice | **idempotent consumer**: table `processed_event` remembers handled events | `common` |
| Browser retries "pay" | **idempotency key** header: the second request returns the first result | `idempotency_record` |
| A called service is slow or down | timeouts + **circuit breaker** (stop calling for 20 s after many failures) | `ServiceClient`, Resilience4j |

Every database has these platform tables: `outbox_event`, `processed_event`, `idempotency_record`.

## 6. Security

- **identity** issues a JWT at login (valid 12 h). Every service checks it itself, no call to identity.
- The **gateway** also checks it, so bad tokens stop at the door.
- Each service decides **what you may do** (e.g. only the owner can cancel a booking).
- `/internal/...` needs a short-lived **service token** (10 min) that only services have.

## 7. Data in each database

| Database | Main tables |
|---|---|
| identity_db | `app_user` |
| catalog_db | `city → venue → screen → seat`, `movie`, `show`, `show_price` |
| booking_db | `show_info` and `show_seat` (copies built from catalog's events), `booking`, `booking_seat`, `coupon` |
| payment_db | `payment` |
| notification_db | `notification` |
| assistant_db | `chat_message`, `pending_action`, `policy_document` |

Booking keeps its **own copy** of show data from `ShowScheduled` events. So the seat map works even if catalog is down.

## 8. Other parts, in one line each

| Part | How it works |
|---|---|
| **Payments** | built-in sandbox, plus Razorpay and Stripe test mode. Card details go straight to the provider, never to us. A payment can finish by browser callback, webhook, or a reconciliation job; all three are safe to repeat. |
| **Live notifications** | Server-Sent Events: the browser keeps one HTTP response open and the server writes new messages into it |
| **Service discovery** | Kubernetes / Docker DNS: services call `http://booking-service:8083`. No Eureka needed. |
| **Configuration** | shared settings in `common/.../bookkaro-common.yml`; each value can be overridden by an environment variable |
| **Observability** | every log line has a request id and trace id; OpenTelemetry traces across services; Grafana locally on :3001 |
| **Frontend** | feature folders (`features/booking`, `features/movies`...), TanStack Query for server data, small contexts for login and city |

## 9. Design patterns you can point to

| Pattern | Where | Why |
|---|---|---|
| **Database per service** | every service | services change and deploy alone |
| **API Gateway** | `gateway-service` | one front door for the browser |
| **Saga** | booking ↔ payment | no transaction across services |
| **Transactional outbox** | `common/event/outbox` | never lose an event |
| **Strategy** | payment gateways (sandbox, Razorpay, Stripe), refund rules, pricing rules | swap behaviour without `if/else` chains |
| **Adapter** | `BookKaroMcpServer` over the chat tools | same tools, different protocol |
| **Facade** | `ChatAgent` hides the AI model call | one simple method for a complex thing |
| **Template** | `prompts/*.txt` with `{placeholders}` | text outside the code |
| **Repository** | Spring Data JPA in every service | database access in one place |
| **Observer / pub-sub** | Kafka events | services don't know who listens |
| **Circuit breaker** | `ServiceClient`, AI model calls | fail fast instead of hanging |

## 10. Main decisions (and the cost)

| Decision | Why | Cost |
|---|---|---|
| Started as a modular monolith, then split into 6 services | boundaries were proven first; split was cheap | more memory, network errors, harder debugging |
| One Git repo with `common` and `contracts` libraries | one build, shared code in one place | all services in one pipeline |
| Kafka events over HTTP calls | services keep working when others are down | data is briefly out of date (eventual consistency) |
| Choreography, not an orchestrator | the flow is short | harder to follow if it grows |
| Kubernetes DNS, not Eureka | the platform already does it | none here |
| Testcontainers (real Postgres) in tests | found a real bug mocks would have missed | tests need Docker, slower |

## 11. Where to find things in the code

| You want | Open |
|---|---|
| what services say to each other | `backend/contracts/` |
| gateway routes | `backend/services/gateway-service/src/main/resources/application.yml` |
| the saga | `booking/service/BookingService`, `booking/event/PaymentEventsListener`, `payment/event/RefundListener` |
| booking's copy of shows | `booking/event/ShowInventoryProjector` |
| service-to-service HTTP | `common/client/ServiceClient` |
| outbox + Kafka | `common/event/outbox/`, `common/event/KafkaEventTransport` |
