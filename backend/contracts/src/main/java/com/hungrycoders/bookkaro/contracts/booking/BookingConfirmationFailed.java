package com.hungrycoders.bookkaro.contracts.booking;

import com.hungrycoders.bookkaro.common.event.IntegrationEvent;
import java.time.Instant;
import java.util.UUID;

/** Compensation trigger: payment succeeded but the booking could not be confirmed (hold expired). Payment must refund. */
public record BookingConfirmationFailed(UUID eventId, Instant occurredAt, long bookingId, long userId,
                                        long paymentId, String reason)
        implements IntegrationEvent {

    @Override
    public String aggregateKey() {
        return "booking-" + bookingId;
    }
}
