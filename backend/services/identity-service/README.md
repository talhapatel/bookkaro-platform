# identity-service (port 8081)

**Why a separate service:** Security-critical and small. It issues the JWT; every other service verifies tokens on its own, so identity is not called on every request.

| | |
|---|---|
| Owns (database `identity_db`) | users (name, email, phone, BCrypt password hash, role) |
| Public API (through the gateway) | `POST /api/v1/auth/register`, `POST /api/v1/auth/login`, `GET/PATCH /api/v1/users/me` |
| Internal API (service token only) | `GET /internal/v1/users/{id}` (notification-service: where to send a message) |
| Publishes (Kafka) | identity-events: `UserRegistered` |
| Listens to (Kafka) | - |
| Calls over HTTP | - |
| Read first | `AuthService` (register, login, JWT issue) → `AuthController` |

Test alone: `cd backend && ./mvnw -pl services/identity-service -am verify` · in IntelliJ run
`IdentityServiceApplication` (see README.md, "Run a service from IntelliJ"). Design: docs/ARCHITECTURE.md.
