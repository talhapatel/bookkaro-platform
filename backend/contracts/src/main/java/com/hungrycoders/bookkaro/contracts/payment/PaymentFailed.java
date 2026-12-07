package com.hungrycoders.bookkaro.contracts.payment;

import com.hungrycoders.bookkaro.common.event.IntegrationEvent;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** The gateway declined. Booking releases the seats so others can buy them. */
public record PaymentFailed(UUID eventId, Instant occurredAt, long paymentId, long bookingId, long userId,
                            BigDecimal amount, String reason)
        implements IntegrationEvent {

    @Override
    public String aggregateKey() {
        return "booking-" + bookingId;
    }
}
