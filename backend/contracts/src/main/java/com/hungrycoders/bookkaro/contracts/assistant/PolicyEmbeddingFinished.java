package com.hungrycoders.bookkaro.contracts.assistant;

import java.time.Instant;
import java.util.UUID;
import com.hungrycoders.bookkaro.common.event.IntegrationEvent;

public record PolicyEmbeddingFinished(UUID eventId, Instant occurredAt, String documentName,
                                      long userId, boolean succeeded) implements IntegrationEvent {
    public String aggregateKey() { return "policy-" + documentName; }
}
