package com.hungrycoders.bookkaro.contracts.catalog;

import com.hungrycoders.bookkaro.common.event.IntegrationEvent;
import java.time.Instant;
import java.util.UUID;

/** Published when an admin cancels a show: booking cancels and refunds every ticket. */
public record ShowCancelled(UUID eventId, Instant occurredAt, long showId, String reason)
        implements IntegrationEvent {

    public static ShowCancelled of(long showId, String reason) {
        return new ShowCancelled(UUID.randomUUID(), Instant.now(), showId, reason);
    }

    @Override
    public String aggregateKey() {
        return "show-" + showId;
    }
}
