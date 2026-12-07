package com.hungrycoders.bookkaro.common.event.outbox;

import com.hungrycoders.bookkaro.common.event.EventPublisher;
import com.hungrycoders.bookkaro.common.event.IntegrationEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;

/**
 * <b>Transactional Outbox</b> pattern - the publishing half.
 *
 * <p>Problem ("dual write"): we must save the booking AND send "BookingConfirmed". If we save then
 * crash before sending, other services never hear about it. If we send then the DB rolls back,
 * they hear about something that never happened.
 *
 * <p>Fix: write the event into an {@code outbox_event} table IN THE SAME DB TRANSACTION as the
 * business change. Either both are committed or neither. {@link OutboxRelay} delivers it later.
 */
@Component
class OutboxEventPublisher implements EventPublisher {

    private static final Logger log = LoggerFactory.getLogger(OutboxEventPublisher.class);

    private final OutboxRepository outbox;
    private final ObjectMapper json;
    private final Clock clock;

    OutboxEventPublisher(OutboxRepository outbox, ObjectMapper json, Clock clock) {
        this.outbox = outbox;
        this.json = json;
        this.clock = clock;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY) // fail fast if someone forgets the business transaction
    public void publish(IntegrationEvent event) {
        String payload = json.writeValueAsString(event);
        outbox.save(new OutboxMessage(event.eventId(), event.getClass().getName(),
                event.aggregateKey(), payload, clock.instant()));
        log.debug("Queued {} key={}", event.getClass().getSimpleName(), event.aggregateKey());
    }
}
