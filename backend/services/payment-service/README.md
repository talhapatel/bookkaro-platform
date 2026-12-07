# payment-service (port 8084)

**Why a separate service:** External providers, compliance, its own release rhythm. Money logic isolated from seat logic.

| | |
|---|---|
| Owns (database `payment_db`) | payments (method, status, provider references, refunds) |
| Public API (through the gateway) | `GET /api/v1/payments/options`, `POST /api/v1/payments`, `/payments/{id}/razorpay/verify`, `/payments/{id}/refresh`; webhooks `/api/v1/webhooks/razorpay|stripe` |
| Internal API (service token only) | `POST /internal/v1/payments/sandbox-card` (assistant, after the customer confirmed) |
| Publishes (Kafka) | payment-events: `PaymentSucceeded`, `PaymentFailed`, `PaymentRefunded` |
| Listens to (Kafka) | booking-events (refunds, compensation) |
| Calls over HTTP | booking-service `findPayable` - amount and hold status, right before charging |
| Read first | `PaymentService.pay` (remote call outside the DB transaction) → `gateway/` → `event/RefundListener` |

Test alone: `cd backend && ./mvnw -pl services/payment-service -am verify` · in IntelliJ run
`PaymentServiceApplication` (see docs/START_HERE.md §6). Folders: docs/CODE_STRUCTURE.md §2.
