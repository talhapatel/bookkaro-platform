package com.hungrycoders.bookkaro.common.event;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * Delivers events to {@code @EventListener} methods in the same JVM.
 * Listeners run synchronously inside the relay's transaction: if any listener fails,
 * the whole delivery rolls back and the outbox retries it later.
 */
@Component
@ConditionalOnProperty(name = "bookkaro.events.transport", havingValue = "in-process", matchIfMissing = true)
class InProcessEventTransport implements EventTransport {

    private final ApplicationEventPublisher spring;

    InProcessEventTransport(ApplicationEventPublisher spring) {
        this.spring = spring;
    }

    @Override
    public void send(String eventType, String key, String payload, IntegrationEvent event) {
        spring.publishEvent(event);
    }
}
