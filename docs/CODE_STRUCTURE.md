# Code structure — where is what?

BookKaro is one Spring Boot app made of **modules**. Every module looks the same inside, so once you know
one, you know all of them. This is the layout most Spring teams use (controller / service / repository /
entity), plus a few clearly named extras.

## 1. The big picture

```
backend/
├── shared/bookkaro-common/     code every module needs: errors, security (JWT), events + outbox, rate limits
├── modules/
│   ├── identity/      users, login, JWT                      identity-api + identity-core
│   ├── catalog/       cities, cinemas, screens, movies, shows catalog-api  + catalog-core
│   ├── booking/       seat holds, pricing, bookings, refunds  booking-api  + booking-core
│   ├── payment/       payments, gateways, webhooks            payment-api  + payment-core
│   ├── notification/  email / SMS / in-app from events        notification-core
│   └── assistant/     Gen AI: chat, RAG, tools, MCP           assistant-core
└── app/bookkaro-app/          main class, application.yml, demo data, integration tests

frontend/src/
├── app/            layout + routes
├── features/<x>/   one folder per screen area (movies, booking, payment, admin, assistant, help...)
│                   page components + api.js (its HTTP calls)
└── shared/         http client, UI components, hooks, formatting
```

**-api vs -core:** `booking-api` holds only interfaces and event records (`BookingQueries`, `BookingCommands`,
`BookingConfirmed`...). Other modules depend on the `-api` jar, never on `-core`. That is what makes each module
extractable into its own microservice later ([MICROSERVICES_MIGRATION.md](MICROSERVICES_MIGRATION.md)).
`ArchitectureTest` fails the build if someone takes a shortcut.

## 2. Inside a module (same everywhere)

```
booking-core/src/main/java/com/hungrycoders/bookkaro/booking/
├── controller/   BookingController, BookingAdminController        HTTP: validate input, call a service, return a DTO
├── service/      BookingService, SeatMapService, OfferService ...  use cases, one @Transactional method = one business action
├── repository/   BookingRepository, ShowSeatRepository ...         Spring Data JPA
├── entity/       Booking, ShowSeat, Coupon, BookingStatus ...      JPA entities + enums (+ their own small rules)
├── dto/          BookingViews                                      what the API returns (never an entity)
├── event/        PaymentEventsListener, ShowInventoryProjector     reacts to OTHER modules' events
├── scheduler/    HoldExpiryScheduler                               @Scheduled jobs
├── rules/        pricing/, refund/, BestSeatFinder                 pure business rules, no Spring, unit-tested
└── config/       BookingConfig                                     beans, public endpoints
resources/db/migration/booking/V30_*.sql                            Flyway: this module's own schema
```

Request flow, always the same direction:

```
HTTP → controller → service → repository → database
                       ↓
                  entity / rules (business logic)        service → EventPublisher → other modules' event/ listeners
```

## 3. Module specific folders

| Module | Extra folder | What |
|---|---|---|
| payment | `gateway/` (+ `razorpay/`, `stripe/`) | one class per payment provider behind `PaymentGateway` (Strategy + Adapter) |
| notification | `channel/` | email / SMS / in-app senders behind `NotificationChannel` |
| assistant | `rag/` | documents → chunks → keyword or pgvector search (`PolicyDocumentService`, `UpgradingKnowledgeBase`) |
| assistant | `tools/` | the Java methods the LLM may call (`BookKaroTools`) |
| assistant | `mcp/` | the same tools + documents + prompt templates for external AI clients |

## 4. "Where is ...?"

| I want to change... | Open |
|---|---|
| a REST endpoint | `<module>/controller/*Controller` |
| what happens when you book | `booking/service/BookingService` |
| ticket prices, fees, coupons | `booking/rules/pricing/` |
| refund percentages | `booking/rules/refund/TieredRefundPolicy` (+ the policy text in `assistant/.../policies/cancellation-and-refunds.md`) |
| how "best seats" are chosen (chat booking) | `booking/rules/BestSeatFinder` |
| a database table | `<module>/entity/*` + a new `resources/db/migration/<module>/V*.sql` |
| a payment provider | `payment/gateway/` |
| the chatbot's instructions | `assistant/service/AssistantService.SYSTEM_PROMPT` |
| what the chatbot can do | `assistant/tools/BookKaroTools` |
| "yes / confirm" handling | `assistant/service/ActionService` + `ConfirmationIntent` |
| the AI model list | `assistant/service/AiModelService` + `bookkaro.ai.ollama-models` in `application.yml` |
| RAG documents | built-in: `assistant-core/src/main/resources/assistant/policies/*.md`; uploaded: Admin > AI & RAG |
| MCP tools / resources / prompts | `assistant/mcp/BookKaroMcpServer` |
| demo data (movies, posters, users) | `app/bookkaro-app/.../demo/DemoDataSeeder` |
| security rules (who can call what) | `common/security/SecurityConfig` + each module's `config/` (`PublicEndpoints`) |
| an admin screen | `frontend/src/features/admin/tabs/*Tab.jsx` + `features/admin/api.js` |

## 5. Naming conventions

| Suffix | Meaning | Example |
|---|---|---|
| `*Controller` | HTTP endpoint | `CatalogAdminController` |
| `*Service` | business use case | `PaymentService` |
| `*Repository` / `*Store` | database access (JPA / plain JDBC) | `BookingRepository`, `PendingActionStore` |
| `*View`, `*Views`, `*Reply` | response DTO | `BookingViews.BookingView` |
| `*Listener`, `*Projector`, `*EventHandlers` | reacts to events | `RefundListener` |
| `*Scheduler`, `*Job` | background job | `PaymentReconciliationJob` |
| `*Queries`, `*Commands` (in -api) | what other modules may ask / tell this module | `BookingCommands` |
| `*IT` | integration test (real Postgres) | `BookingFlowIT` |
