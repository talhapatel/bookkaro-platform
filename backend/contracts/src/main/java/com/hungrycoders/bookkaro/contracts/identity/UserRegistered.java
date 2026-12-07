package com.hungrycoders.bookkaro.contracts.identity;

import com.hungrycoders.bookkaro.common.event.IntegrationEvent;

import java.time.Instant;
import java.util.UUID;

/** Published when a new customer signs up. Notification sends a welcome message. */
public record UserRegistered(UUID eventId, Instant occurredAt, long userId, String name, String email)
        implements IntegrationEvent {

    public static UserRegistered of(long userId, String name, String email) {
        return new UserRegistered(UUID.randomUUID(), Instant.now(), userId, name, email);
    }

    @Override
    public String aggregateKey() {
        return "user-" + userId;
    }
}
