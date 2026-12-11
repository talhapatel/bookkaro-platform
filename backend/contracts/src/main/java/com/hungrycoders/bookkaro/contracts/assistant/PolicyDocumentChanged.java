package com.hungrycoders.bookkaro.contracts.assistant;

import java.time.Instant;
import java.util.UUID;

import com.hungrycoders.bookkaro.common.event.IntegrationEvent;

/** Legacy event type retained for deserializing previously queued outbox messages. */
public record PolicyDocumentChanged(UUID eventId, Instant occurredAt, String documentName) implements IntegrationEvent {

    public static PolicyDocumentChanged of(String documentName, Instant now) {
        return new PolicyDocumentChanged(UUID.randomUUID(), now, documentName);
    }

    /** Events for the same document stay in order on Kafka. */
    @Override
    public String aggregateKey() {
        return "policy-" + documentName;
    }
}
