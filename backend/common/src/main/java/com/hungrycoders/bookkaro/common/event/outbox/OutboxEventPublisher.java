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
 * Writes events to the {@code outbox_event} table in the caller's transaction, so the event is stored only if
 * the business change commits. {@link OutboxRelay} sends them to Kafka afterwards.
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
    @Transactional(propagation = Propagation.MANDATORY) // must be called inside a transaction
    public void publish(IntegrationEvent event) {
        String payload = json.writeValueAsString(event);
        outbox.save(new OutboxMessage(event.eventId(), event.getClass().getName(),
                event.aggregateKey(), payload, clock.instant()));
        log.debug("Queued {} key={}", event.getClass().getSimpleName(), event.aggregateKey());
    }
}
