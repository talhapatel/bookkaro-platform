package com.hungrycoders.bookkaro.common.event;

import java.time.Instant;
import java.util.UUID;

/**
 * A fact that already happened in one module and that OTHER modules may react to
 * ("BookingConfirmed", "PaymentSucceeded").
 *
 * <p>Integration events are the ONLY way modules talk asynchronously. They are immutable records,
 * live in the publisher's {@code -api} module (the contract) and travel through the outbox,
 * so they survive crashes and can later go over Kafka between microservices unchanged.
 */
public interface IntegrationEvent {

    /** Unique id: consumers use it to ignore duplicates (at-least-once delivery!). */
    UUID eventId();

    Instant occurredAt();

    /** Partition/ordering key, e.g. the booking id. Events with the same key stay in order on Kafka. */
    String aggregateKey();
}
