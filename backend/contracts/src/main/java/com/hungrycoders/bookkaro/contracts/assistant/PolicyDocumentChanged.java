package com.hungrycoders.bookkaro.contracts.assistant;

import java.time.Instant;
import java.util.UUID;

import com.hungrycoders.bookkaro.common.event.IntegrationEvent;

/**
 * A policy document was uploaded, replaced, deleted, or an admin asked to embed it again.
 * Sent through the outbox to Kafka; the assistant's vector index then (re)makes or removes its vectors.
 *
 * @param documentName the document's name, e.g. "food-and-beverages"
 * @param forceReembed true = embed again even if the text did not change (the "Re-embed" button)
 */
public record PolicyDocumentChanged(UUID eventId, Instant occurredAt, String documentName, boolean forceReembed)
        implements IntegrationEvent {

    public static PolicyDocumentChanged of(String documentName, boolean forceReembed, Instant now) {
        return new PolicyDocumentChanged(UUID.randomUUID(), now, documentName, forceReembed);
    }

    /** Events for the same document stay in order on Kafka. */
    @Override
    public String aggregateKey() {
        return "policy-" + documentName;
    }
}
