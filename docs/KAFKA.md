# Kafka in BookKaro - explained with real use cases

> Goal: after this page you can explain Kafka in an interview using BookKaro as your example, and find every piece in the code.

## 1. Why do we need a message broker at all?

After a payment succeeds, **three** things must happen: booking confirms the seats, notification sends the e-ticket,
(tomorrow) analytics counts revenue. Options:

| Option | Problem |
|---|---|
| payment-service calls booking, then notification, then analytics over HTTP | payment must know every consumer; if notification is down, does the payment fail? Every new consumer = change payment. |
| **payment publishes "PaymentSucceeded" once; whoever cares subscribes** | ✅ payment knows nobody. A consumer that is down catches up later. New consumers need zero changes in payment. |

That is **publish/subscribe** with a durable log - Kafka.

## 2. Kafka in 8 words (with BookKaro examples)

| Concept | Meaning | In BookKaro |
|---|---|---|
| **Broker** | a Kafka server that stores messages | the `kafka` container / StatefulSet (one node locally; 3+ in production) |
| **Topic** | a named, append-only log of messages | `booking-events`, `payment-events`, `catalog-events`, `identity-events` |
| **Partition** | a topic is split into N ordered logs, for parallelism | 3 partitions per topic (`KafkaTopicConfig`) |
| **Key** | decides the partition; same key → same partition → **in order** | `aggregateKey()`: `booking-981`, `show-42` - all events of one booking stay in order |
| **Offset** | position of a message in a partition | a consumer remembers "I have read up to offset 517" |
| **Producer** | writes messages | `KafkaEventTransport` (called by the outbox relay) |
| **Consumer group** | a set of consumers that share the work of a topic | `groupId = spring.application.name` → `booking-service`, `notification-service` |
| **Retention** | how long messages are kept (default 7 days), even after being read | a new service can replay history |

### Consumer groups - the most important idea

```
                       payment-events  (3 partitions)
                      ┌────────────┬────────────┬────────────┐
                      │ P0         │ P1         │ P2         │
                      └─────┬──────┴─────┬──────┴─────┬──────┘
 group "booking-service"    │            │            │        each partition -> ONE booking pod
   booking pod A  ◄─────────┘            │            │        (2 pods share the 3 partitions)
   booking pod B  ◄──────────────────────┴────────────┘
 group "notification-service"   ALL partitions -> notification pod  (it gets every message too)
```

- **Different groups = broadcast**: booking AND notification both get every `PaymentSucceeded`.
- **Same group = load balancing**: two booking pods split the partitions; each message is handled by ONE of them.
  This is why the HPA can add booking pods and Kafka automatically spreads the work (**up to 3 pods = 3 partitions**).
- Order is guaranteed **per partition** only - so we use the booking id as the key: all events about booking 981
  arrive in order, events about different bookings are processed in parallel.

## 3. The BookKaro event map

| Event | Topic | Producer | Consumers - and what they do |
|---|---|---|---|
| `UserRegistered` | identity-events | identity | notification → welcome message |
| `ShowScheduled` (with seat layout + prices) | catalog-events | catalog | booking → builds `show_info` + `show_seat` (its own copy) |
| `ShowCancelled` | catalog-events | catalog | booking → cancels all bookings of the show, full refund |
| `PaymentSucceeded` | payment-events | payment | booking → confirm seats (notification waits for BookingConfirmed) |
| `PaymentFailed` | payment-events | payment | booking → keep the hold · notification → "payment failed" |
| `PaymentRefunded` | payment-events | payment | notification → "refund issued" |
| `BookingConfirmed` | booking-events | booking | notification → e-ticket |
| `BookingCancelled` (+ refund amount) | booking-events | booking | payment → refund · notification → "cancelled" |
| `BookingExpired` | booking-events | booking | notification → "your hold expired" |
| `BookingConfirmationFailed` | booking-events | booking | payment → **compensation**: refund |

Events are Java records in the `contracts` library, e.g.

```java
public record PaymentSucceeded(UUID eventId, Instant occurredAt, long paymentId, long bookingId, long userId,
                               BigDecimal amount, PaymentMethod method, String providerReference) implements IntegrationEvent {
    public String aggregateKey() { return "booking-" + bookingId; }   // -> Kafka message key
}
```

On the wire: value = JSON, key = `booking-981`, header `bk-event-type` = the record's class name.

## 4. The life of one message (end to end)

```
payment-service                                                  booking-service
──────────────                                                   ───────────────
@Transactional pay():                                            KafkaEventBridge (@KafkaListener, group booking-service)
  1. UPDATE payment SET status='SUCCEEDED'                         5. reads the record, JSON -> PaymentSucceeded
  2. INSERT outbox_event (PaymentSucceeded)   <- same TX           6. in ONE DB transaction:
  COMMIT                                                               - processed_event insert (duplicate? -> skip)
OutboxRelay (every 500 ms):                                            - PaymentEventsListener: confirm seats
  3. send to topic payment-events, key booking-981                     - outbox_event insert (BookingConfirmed)
  4. broker acks (acks=all) -> mark PUBLISHED                       COMMIT -> 7. commit the Kafka offset
```

Code: `OutboxEventPublisher` (1-2) → `OutboxRelay` + `KafkaEventTransport` (3-4) → `KafkaEventBridge` (5-7) →
your plain `@EventListener` method. Listeners do not know Kafka exists - in tests the same listeners run with the
`in-process` transport.

## 5. Delivery guarantees (interview favourite)

| Guarantee | Meaning | Where it would break | Our protection |
|---|---|---|---|
| At-most-once | may lose messages | commit offset before processing | we never do that |
| **At-least-once** (ours) | never lost, may duplicate | crash after work, before offset commit; producer retry | idempotent consumers (`processed_event`), `enable.idempotence=true` on the producer |
| Exactly-once | Kafka transactions, only Kafka-to-Kafka | DB + Kafka in one TX is not possible | at-least-once + idempotency = *effectively* exactly once |

Settings (`bookkaro-common.yml`): `acks: all` (wait until replicas have it), `enable.idempotence: true`,
`enable-auto-commit: false` + `ack-mode: record` (offset committed after our listener finished),
`auto-offset-reset: earliest` (a brand-new consumer group starts from the beginning - that is how a fresh
booking-service rebuilds its seat inventory from all `ShowScheduled` events still in the topic).

## 6. When things go wrong

| Situation | What happens |
|---|---|
| Kafka is down | business transactions still commit; events wait in the outbox and are sent when Kafka is back |
| booking-service is down | messages wait in the topic; booking reads them when it starts (from its last committed offset) |
| a listener throws (e.g. refund provider down) | transaction rolls back, offset not committed → Kafka redelivers → retry. Spring Kafka's default error handler retries a few times then logs and skips. **Production**: configure a `DefaultErrorHandler` with backoff + a **dead-letter topic** (`payment-events.DLT`) and alert on it. |
| same event twice | `processed_event` says "seen" → skipped |
| poison message (no type header / unreadable JSON) | no header: skipped with a warning; bad JSON: retried, then skipped by the error handler; in production → dead-letter topic |

## 7. Kafka vs alternatives

| | Kafka | RabbitMQ | Spring `ApplicationEvent` |
|---|---|---|---|
| Model | durable, replayable log | queue, message deleted after ack | in-memory, one JVM |
| Replay old messages | ✅ (retention) | ❌ | ❌ |
| Throughput | very high | high | n/a |
| Ordering | per partition | per queue | call order |
| Typical use | event streaming, many consumers, audit | task queues, routing rules, RPC | inside one app (tests here) |

Managed options: Confluent Cloud, AWS MSK, Azure Event Hubs (Kafka API), Redpanda (Kafka-compatible).

## 8. See it yourself

```bash
docker compose up -d --build
# Kafka UI is part of it:                             http://localhost:8090
# book and pay in the app, then watch payment-events and booking-events in Kafka UI:
#   key = booking-<id>, header bk-event-type, JSON value, consumer groups and their lag
docker compose exec kafka /opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server localhost:9092 --describe --all-groups
```

Experiments:
1. `docker compose stop notification-service`, book a ticket, wait, `docker compose start notification-service` -
   the bell still shows "Booking confirmed" (it caught up from its offset).
2. `docker compose up -d --scale booking-service=2` - the two pods split the partitions (see `--describe`).
3. `docker compose stop kafka`, pay for a booking (the payment succeeds; the booking stays "confirming"), start Kafka -
   the outbox sends the event and the booking confirms.

## 9. Interview answers in one breath

- *Why Kafka?* "Decoupling: payment publishes once, any number of services react, and a consumer that is down
  catches up from its offset. It is also the audit log of what happened."
- *How do you keep order?* "Message key = aggregate id, so all events of one booking go to one partition."
- *How do you scale consumers?* "Same consumer group, more instances, up to the number of partitions."
- *Exactly once?* "At-least-once delivery plus idempotent consumers; outbox for reliable publishing."
- *Dual write?* "Transactional outbox: event row in the same DB transaction, a relay publishes it."
