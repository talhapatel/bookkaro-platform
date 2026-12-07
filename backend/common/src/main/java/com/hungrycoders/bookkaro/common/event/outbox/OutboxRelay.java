package com.hungrycoders.bookkaro.common.event.outbox;

import com.hungrycoders.bookkaro.common.event.EventTransport;
import com.hungrycoders.bookkaro.common.event.IntegrationEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Limit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;

/**
 * <b>Transactional Outbox</b> - the delivery half ("message relay" / "polling publisher").
 *
 * <p>Every {@code bookkaro.events.relay-interval-ms} it picks due PENDING rows and hands them to the
 * configured {@link EventTransport}. Each row is handled in its own transaction:
 * <ul>
 *   <li>success  -> PUBLISHED</li>
 *   <li>failure  -> retried with exponential backoff, after N attempts -> DEAD (a dead-letter queue you can inspect)</li>
 * </ul>
 * Delivery is therefore AT LEAST ONCE, which is why consumers must be idempotent.
 */
@Component
class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private final OutboxRepository outbox;
    private final EventTransport transport;
    private final ObjectMapper json;
    private final Clock clock;
    private final TransactionTemplate newTx;
    private final int batchSize;
    private final int maxAttempts;

    OutboxRelay(OutboxRepository outbox, EventTransport transport, ObjectMapper json, Clock clock,
                PlatformTransactionManager txManager,
                @Value("${bookkaro.events.relay-batch-size:50}") int batchSize,
                @Value("${bookkaro.events.max-attempts:8}") int maxAttempts) {
        this.outbox = outbox;
        this.transport = transport;
        this.json = json;
        this.clock = clock;
        this.newTx = new TransactionTemplate(txManager);
        this.newTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.batchSize = batchSize;
        this.maxAttempts = maxAttempts;
    }

    @Scheduled(fixedDelayString = "${bookkaro.events.relay-interval-ms:500}")
    public void relay() {
        var due = newTx.execute(status -> outbox.findDueIds(clock.instant(), Limit.of(batchSize)));
        if (due == null) return;
        for (Long id : due) {
            try {
                newTx.executeWithoutResult(status -> deliver(id));
            } catch (RuntimeException failure) {
                Throwable root = failure;
                while (root.getCause() != null) root = root.getCause();
                String reason = root.getClass().getSimpleName() + ": " + root.getMessage();
                log.warn("Outbox delivery failed for message {}: {}", id, reason);
                newTx.executeWithoutResult(status -> outbox.findById(id)
                        .ifPresent(message -> message.markFailed(reason, clock.instant(), maxAttempts)));
            }
        }
    }

    private void deliver(Long id) {
        // Another instance may already hold the row -> skip silently.
        outbox.lockPending(id).ifPresent(message -> {
            try {
                Class<?> type = Class.forName(message.getEventType());
                var event = (IntegrationEvent) json.readValue(message.getPayload(), type);
                transport.send(message.getEventType(), message.getAggregateKey(), message.getPayload(), event);
            } catch (RuntimeException e) {
                throw e;
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            message.markPublished(clock.instant());
        });
    }
}
