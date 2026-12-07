package com.hungrycoders.bookkaro.contracts.booking;

import com.hungrycoders.bookkaro.common.event.IntegrationEvent;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/** Published when payment succeeded and seats are now BOOKED. Notification sends the e-ticket. */
public record BookingConfirmed(UUID eventId, Instant occurredAt, long bookingId, String bookingRef,
                               long userId, long showId, String movieTitle, String venueName,
                               LocalDateTime showTime, List<String> seats, BigDecimal totalAmount)
        implements IntegrationEvent {

    @Override
    public String aggregateKey() {
        return "booking-" + bookingId;
    }
}
