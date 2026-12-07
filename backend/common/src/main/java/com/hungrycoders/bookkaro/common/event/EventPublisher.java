package com.hungrycoders.bookkaro.common.event;

/**
 * Port for publishing integration events.
 *
 * <p>Business code depends on this tiny interface, not on Kafka or Spring events
 * (Dependency Inversion). The implementation is the transactional outbox.
 */
public interface EventPublisher {

    /** Must be called inside the business transaction: the event is stored atomically with the data change. */
    void publish(IntegrationEvent event);
}
