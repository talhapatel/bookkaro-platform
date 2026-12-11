# notification-service (port 8085)

**Why a separate service:** A pure event consumer: nobody calls it to "send an email". It can be slow or down without affecting bookings.

| | |
|---|---|
| Owns (database `notification_db`) | inbox messages |
| Public API (through the gateway) | `GET /api/v1/notifications`, `POST /api/v1/notifications/{id}/read` |
| Internal API (service token only) | - |
| Publishes (Kafka) | - |
| Listens to (Kafka) | identity-events, booking-events, payment-events |
| Calls over HTTP | identity-service - the customer's email and phone |
| Read first | `event/NotificationEventHandlers` → `NotificationDispatcher` → `channel/` (email, SMS, in-app) |

Test alone: `cd backend && ./mvnw -pl services/notification-service -am verify` · in IntelliJ run
`NotificationServiceApplication` (see README.md, "Run a service from IntelliJ"). Design: docs/ARCHITECTURE.md.
