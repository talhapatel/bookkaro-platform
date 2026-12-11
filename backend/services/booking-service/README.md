# booking-service (port 8083)

**Why a separate service:** The hard, write-heavy core with strict consistency. It calls nobody synchronously, so it keeps working when other services are down.

| | |
|---|---|
| Owns (database `booking_db`) | seat inventory per show (`show_seat`), show snapshots (`show_info`), bookings, coupons |
| Public API (through the gateway) | `GET /api/v1/seat-maps/{showId}`, `POST /api/v1/bookings/price-preview`, `POST/GET /api/v1/bookings`, `/bookings/{id}/cancel`, `/offers`; admin `/api/v1/admin/bookings/**` |
| Internal API (service token only) | `/internal/v1/bookings/{id}/payable`, `/recent`, `/availability/{showId}`, `/hold-best-seats`, `/{id}/cancellation-quote`, `/{id}/cancel` (payment, assistant) |
| Publishes (Kafka) | booking-events: `BookingConfirmed`, `BookingCancelled`, `BookingExpired`, `BookingConfirmationFailed` |
| Listens to (Kafka) | catalog-events (build the inventory), payment-events (confirm / keep hold) |
| Calls over HTTP | - |
| Read first | `ShowSeatRepository.claim` (atomic hold) → `BookingService` (hold, confirmPaid, cancel) → `rules/` (pricing, refunds, best seats) |

Test alone: `cd backend && ./mvnw -pl services/booking-service -am verify` · in IntelliJ run
`BookingServiceApplication` (see README.md, "Run a service from IntelliJ"). Design: docs/ARCHITECTURE.md.
