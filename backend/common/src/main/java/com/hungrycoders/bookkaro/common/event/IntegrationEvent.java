package com.hungrycoders.bookkaro.common.event;

import java.time.Instant;
import java.util.UUID;

/**
 * A fact that already happened in one service and that OTHER services may react to
 * ("BookingConfirmed", "PaymentSucceeded").
 *
 * <p>Integration events are the ONLY way services talk asynchronously. They are immutable records,
 * live in the contracts library ({@code contracts.<publisher>}) and travel through the outbox to Kafka,
 * so they survive crashes of both the publisher and the consumers.
 */
public interface IntegrationEvent {

    /** Unique id: consumers use it to ignore duplicates (at-least-once delivery!). */
    UUID eventId();

    Instant occurredAt();

    /** Partition/ordering key, e.g. the booking id. Events with the same key stay in order on Kafka. */
    String aggregateKey();
}
