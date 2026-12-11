package com.hungrycoders.bookkaro.contracts.assistant;

import java.time.Instant;
import java.util.UUID;

import com.hungrycoders.bookkaro.common.event.IntegrationEvent;

/**
 * A policy document was saved (uploaded, replaced, copied from the built-in files, or "Re-embed" was clicked)
 * and is waiting to be turned into vectors. Sent through the outbox to Kafka; the assistant's embedding job
 * picks it up straight away. (If the event is late or lost, the job's 30-second check still finds the document.)
 *
 * @param documentName the document's name, e.g. "food-and-beverages"
 */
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
