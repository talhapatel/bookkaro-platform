# Observability: logs, metrics, traces

"Is it working?" in production is answered by three signals. All three are wired up here.

| Signal | Question it answers | In BookKaro |
|---|---|---|
| **Logs** | What exactly happened in this request? | every line has `[service] [requestId] [traceId]`; the gateway creates the request id and every service forwards it; JSON logs with `SPRING_PROFILES_ACTIVE=json-logs` |
| **Metrics** | How much / how fast / how often, over time? | Micrometer → OTLP → Prometheus (also `/actuator/prometheus`) |
| **Traces** | Where did the time go inside ONE request? | Micrometer Tracing + OpenTelemetry → Tempo |

## Try it

```bash
docker compose up -d --build
# open http://localhost:3001  (Grafana, no login - always part of the stack)
```

Make a booking in the UI, then in Grafana:

1. **Explore → Tempo → Search** → service `payment-service` → open a `POST /api/v1/payments` trace. You will see
   the HTTP span, the **call to booking-service** (`GET /internal/v1/bookings/{id}/payable`) with booking's own
   spans nested inside it - one trace across two services - and a ~250 ms gap: the (mock) payment gateway call,
   made **outside** the DB transaction.
2. **Explore → Prometheus**, type `bookkaro` in the metric browser and try (add `{application="booking-service"}` to look at one service):

| What | PromQL (names may carry a unit suffix depending on the exporter) |
|---|---|
| Business events per minute by type | `sum by (type) (rate(bookkaro_events_delivered_total[5m])) * 60` |
| Seat-hold conflicts (lost races) | `rate(bookkaro_booking_holds_total{outcome="seats_unavailable"}[5m])` |
| Payment success ratio | `sum(rate(bookkaro_payments_total{status="SUCCEEDED"}[15m])) / sum(rate(bookkaro_payments_total[15m]))` |
| Outbox backlog (should be ~0) | `bookkaro_outbox_events{status="PENDING"}` |
| Dead events (should be 0) | `bookkaro_outbox_events{status="DEAD"}` |
| AI answers: real AI vs fallback | `sum by (mode) (rate(bookkaro_assistant_latency_count[15m]))` |
| HTTP p95 latency per endpoint | `histogram_quantile(0.95, sum by (le, uri) (rate(http_server_requests_seconds_bucket[5m])))` |

3. Copy a `traceId` from a service log line (`docker compose logs booking-service`) and paste it into Tempo:
   logs ↔ traces correlation.

## On the live server

The server does not run Grafana: monitoring that lives on the machine it watches dies with it. The services send
the same OpenTelemetry traces and metrics to **Grafana Cloud** (free) once `deploy/server/grafana-cloud.sh` has stored
its address and key in OpenBao. Setup: [PRODUCTION_EXPLAINED.md §3d](PRODUCTION_EXPLAINED.md#3d-monitoring-outside-the-server-grafana-cloud-free).

## Where the code is

| What | File |
|---|---|
| Every integration event counted by type | `common/observability/EventMetrics.java` |
| Outbox backlog / dead-letter gauges | `common/observability/OutboxMetrics.java` |
| Seat-hold outcomes, confirmed booking amounts | `BookingService` (`bookkaro.booking.*`) |
| Payment counts and gateway latency | `PaymentService` (`bookkaro.payments`, `bookkaro.payment.gateway.latency`) |
| AI latency by mode/provider, tool usage | `AssistantService` (`bookkaro.assistant.*`) |
| Request id in logs and response header | `common/web/CorrelationIdFilter.java` |
| Export configuration | `application.yml` → `management.*`, `docker-compose.yml` → `observability` service |

Spring AI also emits its own observations (model latency, token usage) — search `gen_ai` in the metric browser.

## Alerts you would create in production (SLO thinking)

- Booking API availability < 99.9% over 30 min (5xx ratio).
- p95 latency of `POST /api/v1/bookings` > 500 ms.
- `bookkaro_outbox_events{status="PENDING"} > 100` for 5 min → relay or broker problem.
- `bookkaro_outbox_events{status="DEAD"} > 0` → someone must look at a failed event.
- Payment success ratio drops below its usual level → gateway incident.
- Assistant fallback ratio > 50% → the LLM is down or too slow.
