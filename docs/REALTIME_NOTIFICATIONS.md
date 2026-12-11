# Real-time notifications with Server-Sent Events (SSE)

When a booking is confirmed, the bell 🔔 updates and a toast pops up **within about a second**, without the page
asking. This page explains how that works, why we picked SSE, and where its limits are.

## 1. Three ways to get "new data" into a browser

| | Polling | **Server-Sent Events (SSE)** | WebSocket |
|---|---|---|---|
| How | Browser asks every N seconds | Browser opens ONE request, server keeps writing into it | Upgraded TCP connection, both sides talk |
| Direction | browser → server | **server → browser** | both ways |
| Protocol | plain HTTP | **plain HTTP** (`Content-Type: text/event-stream`) | `ws://` / `wss://` (separate protocol) |
| Delay | up to N seconds | ~instant | ~instant |
| Wasted requests | many ("nothing new") | none | none |
| Works through nginx, auth filters, Gateway API | yes | **yes** (with buffering off) | needs Upgrade support everywhere |
| Good for | rarely-changing data | **notifications, live scores, progress bars** | chat, games, collaborative editing |

Notifications only go **one way** (server → user), so SSE is the simplest tool that fits. Before this change the
bell polled every 15 seconds: up to 15 s late, and 240 requests an hour per open tab, mostly answered "nothing new".

## 2. The whole journey

```
 browser tab                                  notification-service                       other services
 ───────────                                  ────────────────────                       ──────────────
 GET /api/v1/notifications/stream  ─────────►  NotificationController.stream()
   Authorization: Bearer <jwt>                  └─ NotificationStream.subscribe(userId)
                                                   keeps an SseEmitter in memory
 ◄──── event: connected                                                                  booking-service
                                                                                          confirms booking
                                                                                              │
                                                NotificationEventHandlers  ◄── Kafka ── BookingConfirmed
                                                 └─ InAppChannel.send()
                                                     saves Notification row
                                                     publishes NotificationCreated (Spring event)
                                                 ── transaction COMMITS ──
                                                NotificationStream.on(NotificationCreated)
 ◄──── event: notification          ◄──────────  writes to every open emitter of that user
       data: {"id":42,"title":"Booking confirmed - BK7X..."}
 React: invalidate bell query + toast
                                                every 25 s:
 ◄──── : keep-alive                 ◄──────────  NotificationStream.heartbeat()
```

What the bytes on the wire look like (try it: `curl -N -H "Authorization: Bearer $TOKEN" localhost:3000/api/v1/notifications/stream`):

```
event:connected
data:ok

id:42
event:notification
data:{"id":42,"type":"BOOKING_CONFIRMED","title":"Booking confirmed - BK7X","body":"...","read":false}

:keep-alive
```

Each event is a few `field:value` lines followed by a blank line. A line starting with `:` is a comment.

## 3. Backend: the code

| File | What it does |
|---|---|
| `notification/service/NotificationStream.java` | Registry `userId → open emitters`; `subscribe`, push after commit, 25 s heartbeat |
| `notification/controller/NotificationController.java` | `GET /api/v1/notifications/stream`, `produces = text/event-stream` |
| `notification/channel/InAppChannel.java` | After saving, `publishEvent(new NotificationCreated(saved))` |
| `common/security/SecurityConfig.java` | Permits the `ASYNC` dispatch (see below) |

Four details worth knowing:

1. **Push only after the commit**: `@TransactionalEventListener` runs *after* the database transaction commits. If
   the transaction rolls back, nothing is pushed, so the browser never shows a notification that does not exist.
   (`fallbackExecution = true` makes it also work when there is no transaction.)
2. **Clean up dead tabs**: `onCompletion`, `onTimeout` and `onError` remove the emitter. A failed `send` (tab closed)
   also removes it. Each stream lives at most 30 minutes; the browser simply reconnects.
3. **Heartbeat**: proxies close connections that are silent for too long (nginx default 60 s, Cloudflare ~100 s).
   A comment line every 25 s keeps the connection alive and detects tabs that disappeared.
4. **Spring Security and async**: an `SseEmitter` response is an *async* request. When it ends, the servlet container
   dispatches the same request again with `DispatcherType.ASYNC`. Our JWT filter does not run on that second
   dispatch, so without `dispatcherTypeMatchers(ASYNC).permitAll()` Spring Security answers it with "access denied"
   and the logs fill with errors. The request was already authenticated on the way in, so this is safe.

## 4. Gateway: don't buffer, don't time out

Proxies often **buffer** a backend's response or close a connection that sends nothing for a while. Both break a
stream, so `/api/v1/notifications/stream` has its own route in the gateway (`gateway-service/application.yml`):

```yaml
- id: notification-stream            # listed BEFORE the general /api/v1/notifications/** route
  uri: http://notification-service:8085
  predicates: [ "Path=/api/v1/notifications/stream" ]
  metadata:
    response-timeout: -1             # no timeout: the stream may be quiet between events
```

Spring Cloud Gateway runs on Netty and writes each event out as it arrives, so no buffering setting is needed. The
service also sends `X-Accel-Buffering: no`, which tells any nginx in front not to buffer. On the server, Traefik
(the Ingress) streams responses as they come and has no response timeout by default, so nothing more is needed.

## 5. Frontend: why `fetch` and not `EventSource`?

Browsers have a built-in `EventSource` for SSE, but it **cannot send headers**. Our API needs
`Authorization: Bearer <jwt>`. The common workaround, `?token=...` in the URL, leaks the token into access logs and
browser history. So `useNotificationStream.js` uses `fetch()` and reads the response body as a stream:

```js
const response = await fetch('/api/v1/notifications/stream', { headers: { Authorization: `Bearer ${token}` }, signal })
const reader = response.body.pipeThrough(new TextDecoderStream()).getReader()
for (;;) {
  const { value, done } = await reader.read()       // a chunk of text, whenever the server writes
  ...parseSse(buffer + value)                       // features/notifications/sse.js (unit tested)
}
```

| What | Where |
|---|---|
| Parse the `event:/data:` text format (chunks can cut an event in half) | `features/notifications/sse.js` + `sse.test.js` |
| Connect, reconnect after 5 → 10 → 20 → 30 s, stop on logout/unmount (`AbortController` in the effect cleanup) | `features/notifications/useNotificationStream.js` |
| On `notification`: `invalidateQueries(keys.notifications)` + toast | same hook |
| Poll every 60 s **only while the stream is down** (safety net) | `NotificationBell.jsx` |

The `useEffect` cleanup is the important React lesson: without `abort.abort()`, every login/logout or hot reload
would leave another open connection behind.

## 6. Limits and how you would scale it

- **Emitters live in one JVM.** With 2+ replicas of notification-service, a user connected to replica A will not get
  a notification saved by replica B. Fixes, simplest first:
  - Redis pub/sub: every replica publishes "user 7 has a new notification" and every replica pushes to its own
    connected tabs. (Redis is already in the stack.)
  - Every replica consumes the Kafka topic with its **own** consumer group and pushes to its own tabs (but only one
    group should *save* the notification).
  - Sticky sessions don't solve it: the replica that saves is chosen by Kafka, not by the user.
- **One connection per tab.** Each open stream holds a servlet thread only while it is being written to (async), but
  it does hold a socket. Thousands of users are fine; hundreds of thousands need tuning (or Java 21 virtual threads,
  `spring.threads.virtual.enabled=true`).
- **Missed events**: if the tab was offline, it reconnects and refetches the inbox (`connected` triggers a refresh),
  so nothing is lost. A fuller solution sends `Last-Event-ID` and replays from there.
- HTTP/1.1 browsers allow ~6 connections per domain. Many tabs each with a stream can hit that; HTTP/2 removes the limit.

## 7. Interview questions

- **SSE vs WebSocket?** SSE: one-way, plain HTTP, auto-friendly with proxies and auth. WebSocket: two-way, separate
  protocol. Notifications are one-way → SSE.
- **Why push after commit?** So we never announce data that a rollback removed.
- **How does it scale to many instances?** Fan out with Redis pub/sub (see section 6).
- **How do you authenticate an SSE stream?** `fetch` + `Authorization` header (EventSource can't), or a short-lived
  one-time ticket in the URL, or a cookie.
- **Why a heartbeat?** Proxies drop idle connections; it also detects dead clients.
