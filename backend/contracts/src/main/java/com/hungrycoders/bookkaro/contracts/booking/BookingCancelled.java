package com.hungrycoders.bookkaro.contracts.booking;

import com.hungrycoders.bookkaro.common.event.IntegrationEvent;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Published when a booking is cancelled. If it was paid, payment refunds {@code refundAmount}. */
public record BookingCancelled(UUID eventId, Instant occurredAt, long bookingId, String bookingRef,
                               long userId, boolean wasPaid, BigDecimal refundAmount, String reason)
        implements IntegrationEvent {

    @Override
    public String aggregateKey() {
        return "booking-" + bookingId;
    }
}
