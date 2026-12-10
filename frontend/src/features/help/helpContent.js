// Content of the Help page. Kept as plain data so it is easy to extend: add a scenario = add an object.

/**
 * Built for the PUBLIC demo (VITE_PUBLIC_DEMO=true, set by CI for the published image)? Then the admin login is not
 * shown: anyone could otherwise change the catalog of your live demo. The server's admin password lives in OpenBao.
 */
export const PUBLIC_DEMO = import.meta.env.VITE_PUBLIC_DEMO === 'true'

const ALL_DEMO_ACCOUNTS = [
  { role: 'Customer', label: 'Demo customer', email: 'demo@bookkaro.dev', password: 'Demo@1234' },
  { role: 'Customer 2 (for race tests)', label: 'Customer 2', email: 'priya@bookkaro.dev', password: 'Priya@1234' },
  { role: 'Admin', label: 'Admin', email: 'admin@bookkaro.dev', password: 'Admin@1234', admin: true },
]

export const DEMO_ACCOUNTS = ALL_DEMO_ACCOUNTS.filter((account) => !(PUBLIC_DEMO && account.admin))

export const TEST_PAYMENTS = [
  { what: 'Card - success', value: '4111 1111 1111 1111' },
  { what: 'Card - declined', value: '4000 0000 0000 0002' },
  { what: 'Card - insufficient funds', value: '4000 0000 0000 9995' },
  { what: 'UPI - success', value: 'success@bookkaro' },
  { what: 'UPI - declined', value: 'failure@bookkaro' },
  { what: 'Coupons', value: 'FIRST50 · WEEKEND20 · FLAT100' },
]

export const LOCAL_URLS = [
  { name: 'App', url: 'http://localhost:3000' },
  { name: 'API docs (Swagger, per service)', url: 'http://localhost:3000/swagger/booking/swagger-ui.html' },
  { name: 'Kafka UI - watch events', url: 'http://localhost:8090' },
  { name: 'Grafana - traces, metrics, logs', url: 'http://localhost:3001' },
  { name: 'MCP endpoint', url: 'http://localhost:3000/api/v1/mcp' },
  { name: 'AI status', url: 'http://localhost:3000/api/v1/assistant/status' },
]

/** Which screen uses which system design idea. "where" = the code to read. */
export const SCREEN_CONCEPTS = [
  {
    screen: 'Home & movie list',
    concepts: ['Cache-aside (Redis / in-memory)', 'Pagination + sorting', 'Filter by city', 'Image with graceful fallback (TMDB poster or gradient)'],
    where: 'catalog: CatalogBrowseService (@Cacheable), CacheConfig, TmdbPosterService',
  },
  {
    screen: 'Search bar',
    concepts: ['Specification pattern (dynamic filters)', 'LLM structured output (text -> Java record)', 'Fallback when AI is off'],
    where: 'MovieSpecifications, assistant SmartSearchService',
  },
  {
    screen: 'Movie details & showtimes',
    concepts: ['Microservices: catalog-service owns movies/shows (its own database)', 'DTO / view models (entities never leave the service)'],
    where: 'catalog: CatalogQueryService, CatalogViews',
  },
  {
    screen: 'Seat map',
    concepts: ['Concurrency: atomic conditional UPDATE (no double booking)', 'Seat HOLD with TTL', 'Event-driven projection of inventory (ShowScheduled -> show_seat)', 'Builder for screen layouts'],
    where: 'booking: ShowSeatRepository.claim, ShowInventoryProjector, ScreenLayoutBuilder',
  },
  {
    screen: 'Price summary & coupons',
    concepts: ['Chain of Responsibility (pricing rules)', 'Strategy (discount types)', 'BigDecimal money'],
    where: 'booking: PricingEngine, SeatPriceRule, CouponDiscountRule',
  },
  {
    screen: 'Checkout / payment',
    concepts: ['Idempotency keys (safe retries)', 'Strategy + Router for gateways', 'Circuit breaker', 'Hosted checkout + signed webhooks (Stripe/Razorpay test mode)', 'Never hold a DB transaction during a remote call'],
    where: 'payment: PaymentService, PaymentGatewayRouter, PaymentWebhookController',
  },
  {
    screen: 'Booking confirmed',
    concepts: ['Saga (choreography) across services over Kafka', 'Transactional outbox + relay', 'Idempotent consumer', 'Compensation (refund if the hold expired)'],
    where: 'BookingService.confirmPaid, OutboxRelay, PaymentEventsListener',
  },
  {
    screen: 'My bookings - cancel',
    concepts: ['State machine (PENDING -> CONFIRMED -> CANCELLED)', 'Policy object (tiered refunds)', 'Events -> refund + notification'],
    where: 'Booking, BookingStatus, TieredRefundPolicy, RefundListener',
  },
  {
    screen: 'Notification bell',
    concepts: ['Pub/sub: notification-service only LISTENS to Kafka events', 'Strategy per channel (email, SMS, in-app)', 'Loose coupling'],
    where: 'notification: NotificationEventHandlers, channels/',
  },
  {
    screen: 'Admin',
    concepts: ['Role based access (JWT + Spring Security)', 'Fan-out events (cancel show -> many refunds)', 'Code splitting (admin bundle loads lazily)', 'RAG document ingestion + re-indexing', 'Runtime model management (Ollama pull)'],
    where: 'CatalogAdminService, AiAdminController, PolicyDocumentService, AiModelService, features/admin/tabs/',
  },
  {
    screen: 'Sign in',
    concepts: ['Stateless JWT auth', 'BCrypt password hashing', 'Rate limiting (Redis fixed window per minute)'],
    where: 'identity: AuthService, common/security, RedisRateLimiter',
  },
  {
    screen: 'AI chat (✨ bottom right)',
    concepts: ['RAG (policy documents -> pgvector)', 'Tool calling (LLM calls Java methods)', 'Human in the loop: AI prepares, you confirm', 'Chat memory in Postgres', 'Timeout + circuit breaker + fallback', 'MCP server for external AI clients'],
    where: 'assistant: AssistantService, BookKaroTools, ActionService, BookKaroMcpServer',
  },
]

/** Hands-on scenarios. Each one: steps to do, what to watch, the idea behind it. */
export const SCENARIOS = [
  {
    id: 'happy-path',
    title: '1. Book a ticket (happy path)',
    level: 'Start here',
    steps: ['Sign in as demo@bookkaro.dev', 'Open any movie -> pick a showtime -> select 2 seats', 'Apply coupon FIRST50 -> Proceed', 'Pay with card 4111 1111 1111 1111', 'Open My bookings and the bell 🔔'],
    observe: 'The booking goes PENDING_PAYMENT -> CONFIRMED a moment AFTER the payment. A notification appears without the booking code calling the notification code.',
    concept: 'Saga + transactional outbox + event-driven notifications.',
  },
  {
    id: 'seat-race',
    title: '2. Two people, one seat',
    level: 'Concurrency',
    steps: ['Open the same show in two browsers (one normal, one incognito)', 'Sign in as demo and as priya', 'Select the SAME seat in both and press Proceed at the same time'],
    observe: 'Exactly one wins. The other gets "seats were just booked by someone else" (HTTP 409).',
    concept: 'Atomic conditional UPDATE ... WHERE status = AVAILABLE - the database decides, no Java locks needed.',
  },
  {
    id: 'declined-then-upi',
    title: '3. Card declined, then UPI',
    level: 'Payments',
    steps: ['Hold seats', 'Pay with 4000 0000 0000 0002 (declined)', 'Pay again with UPI success@bookkaro'],
    observe: 'The failed attempt does NOT release your seats; the second payment confirms the booking. Both attempts are listed on the booking.',
    concept: 'Payment attempts are separate from the booking; the hold protects the seats meanwhile.',
  },
  {
    id: 'hold-expiry',
    title: '4. Let a hold expire',
    level: 'Scheduling',
    steps: ['Hold seats and do NOT pay', 'Wait 8 minutes (or start with BOOKING_HOLD_DURATION=PT1M in .env)', 'Reload the seat map'],
    observe: 'Seats become free again and you get a "hold expired" notification.',
    concept: 'TTL + background scheduler with a cluster lock, so only ONE app instance runs the job.',
  },
  {
    id: 'cancel-refund',
    title: '5. Cancel and get a refund',
    level: 'Business rules',
    steps: ['Book a show that is more than 24 h away -> cancel it (100% refund)', 'Book a show 4-24 h away -> cancel (50%)', 'Try a show starting within 4 h'],
    observe: 'Refund amount follows the policy; the convenience fee is never refunded. BookingCancelled reaches payment-service, which refunds.',
    concept: 'Policy object + state machine + compensation event.',
  },
  {
    id: 'admin-cancel',
    title: '6. Admin cancels a whole show',
    level: 'Fan-out',
    steps: ['Book a ticket as demo', 'Sign in as admin@bookkaro.dev -> Admin -> cancel that show', 'Sign back in as demo'],
    observe: 'Every booking of the show is cancelled with a FULL refund and every customer is notified.',
    concept: 'One event (ShowCancelled) -> many reactions in other services. Watch catalog-events and booking-events in Kafka UI.',
  },
  {
    id: 'ai-book',
    title: '7. Book through the AI chat',
    level: 'Gen AI',
    needs: 'a Groq key in .env (free) or the Ollama profile',
    steps: ['Open ✨ and ask the question below', 'Pick a show when asked, say how many seats', 'Press "Confirm & pay" on the yellow card (or reply "yes")'],
    ask: 'Book 2 seats for RRR tomorrow evening',
    observe: 'The model calls findShowtimes then holdSeats (see "tools:" under the answer). It can only HOLD - the payment runs when YOU confirm.',
    concept: 'Tool calling + human-in-the-loop (two-step commit for AI actions).',
  },
  {
    id: 'ai-cancel',
    title: '8. Cancel through the AI chat',
    level: 'Gen AI',
    needs: 'a Groq key in .env (free) or the Ollama profile',
    steps: ['After scenario 7, ask the question below', 'Read the refund on the card, then confirm or keep the booking'],
    ask: 'Cancel my latest booking - how much will I get back?',
    observe: 'myBookings -> requestCancellation tools, refund computed by the SAME TieredRefundPolicy the website uses.',
    concept: 'One source of truth for business rules, many channels (web, chat, MCP).',
  },
  {
    id: 'rag',
    title: '9. Ask a policy question',
    level: 'Gen AI',
    steps: ['Ask the question below', 'Look at "RAG sources" under the answer', 'Works even without AI: basic mode returns the matching policy section'],
    ask: 'Can I get a refund if I cancel 5 hours before the show?',
    observe: 'The answer quotes the policy section it used.',
    concept: 'RAG: retrieve the relevant chunks, put them in the prompt, cite them.',
  },
  {
    id: 'smart-search',
    title: '10. Natural language search',
    level: 'Gen AI',
    steps: ['Type in the search bar: "funny hindi movie tomorrow"'],
    observe: 'The LLM turns your sentence into filters (language, genre, date) - a typed Java record.',
    concept: 'Structured output (.entity(SearchCriteria.class)) with a keyword fallback.',
  },
  {
    id: 'mcp',
    title: '11. Use BookKaro from Claude Desktop / MCP Inspector',
    level: 'Gen AI',
    steps: ['npx @modelcontextprotocol/inspector -> Streamable HTTP -> http://localhost:3000/api/v1/mcp', 'List tools, resources (bookkaro://policies) and prompts (plan-movie-night)', 'For my_bookings / hold_seats add header Authorization: Bearer <token from POST /api/v1/auth/login>'],
    observe: 'confirm_action is marked destructive, so good clients ask you before running it.',
    concept: 'MCP: tools + resources + prompts, reusing the same Java tool code as the chat.',
  },
  {
    id: 'idempotency',
    title: '12. Retry safely (idempotency)',
    level: 'APIs',
    steps: ['Open docs/api.http', 'Send the "hold seats" request twice with the same Idempotency-Key', 'Change the body but keep the key'],
    observe: 'Same booking returned twice; a different body with the same key gets 422.',
    concept: 'Idempotency keys - how real payment APIs survive network retries.',
  },
  {
    id: 'admin-catalog',
    title: '13. Run the cinema as an admin',
    level: 'Admin',
    steps: ['Sign in as admin@bookkaro.dev -> Admin', 'Cities & cinemas: add a city, a cinema and a screen (pick a seat layout)', 'Movies: click a movie, paste a poster image URL, save', 'Shows: schedule the movie on your new screen'],
    observe: 'The new show appears for customers right away; its seats are created by booking-service from the ShowScheduled event on Kafka.',
    concept: 'Catalog hierarchy (City > Cinema > Screen > Show), cache eviction, event-carried state transfer.',
  },
  {
    id: 'rag-upload',
    title: '14. Teach the AI a new document',
    level: 'Gen AI',
    steps: ['Admin -> AI & RAG -> Upload document -> "Use sample" -> Upload & index', 'Click the document to see its chunks', 'Ask the chat the question below'],
    ask: 'How much is the popcorn combo?',
    observe: 'The answer cites "Food and Beverages". Delete the document and ask again - the AI no longer knows.',
    concept: 'RAG ingestion: chunk on headings -> index (keywords or embeddings) -> retrieve -> cite.',
  },
  {
    id: 'model-picker',
    title: '15. Choose a faster AI model',
    level: 'Gen AI',
    needs: 'a Groq key in .env (free) or the Ollama profile',
    steps: ['Open ✨ and pick a model in the header (e.g. qwen2.5:1.5b)', 'Ask the same question with 1.5b and with 3b', 'Admin -> AI & RAG -> Models: download another one (e.g. qwen2.5:7b)'],
    observe: 'Small models answer in a few seconds but skip tools more often; bigger ones book more reliably. Also switch Mode: "guided" (rules + Java, fast) vs "agent" (the AI calls tools itself).',
    concept: 'Model choice is a cost/latency/quality trade-off; routing simple requests through deterministic code (guided) vs a tool-calling agent.',
  },
  {
    id: 'observe',
    title: '16. Follow one request through the system',
    level: 'Ops',
    needs: 'nothing extra (Grafana + Kafka UI are always on)',
    steps: ['Book a ticket', 'Grafana -> Explore -> Tempo: open the trace', 'Kafka UI -> topics payment-events, booking-events'],
    observe: 'One trace across gateway -> payment-service -> booking-service -> Postgres; the events as JSON in Kafka.',
    concept: 'Distributed tracing, metrics and correlation ids - how you debug microservices.',
  },
]
