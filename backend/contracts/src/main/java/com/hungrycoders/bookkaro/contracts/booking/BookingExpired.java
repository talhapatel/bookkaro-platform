package com.hungrycoders.bookkaro.contracts.booking;

import com.hungrycoders.bookkaro.common.event.IntegrationEvent;
import java.time.Instant;
import java.util.UUID;

/** Published when a seat hold timed out before payment. Seats went back on sale. */
public record BookingExpired(UUID eventId, Instant occurredAt, long bookingId, String bookingRef,
                             long userId)
        implements IntegrationEvent {

    @Override
    public String aggregateKey() {
        return "booking-" + bookingId;
    }
}
