# catalog-service (port 8082)

**Why a separate service:** Read-heavy browsing (cached in Redis) vs admin writes. Booking never calls it: it receives shows as events.

| | |
|---|---|
| Owns (database `catalog_db`) | cities, cinemas (venues), screens + seat layouts, movies, shows + prices |
| Public API (through the gateway) | `GET /api/v1/cities`, `/movies`, `/movies/{id}`, `/movies/{id}/showtimes`, `/venues`, `/shows/{id}`; admin `/api/v1/admin/catalog/**` |
| Internal API (service token only) | `/internal/v1/catalog/shows/{id}`, `/shows`, `/movies`, `/cities`, `/movie-titles` (assistant-service) |
| Publishes (Kafka) | catalog-events: `ShowScheduled` (with the whole seat layout + prices), `ShowCancelled` |
| Listens to (Kafka) | - |
| Calls over HTTP | - |
| Read first | `CatalogAdminService.scheduleShow` (validation + event) and `CatalogBrowseService` (@Cacheable) |

Test alone: `cd backend && ./mvnw -pl services/catalog-service -am verify` · in IntelliJ run
`CatalogServiceApplication` (see README.md, "Run a service from IntelliJ"). Design: docs/ARCHITECTURE.md.
