package com.hungrycoders.bookkaro.contracts.payment;

import com.hungrycoders.bookkaro.common.event.IntegrationEvent;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Money captured. Booking listens and confirms the seats. */
public record PaymentSucceeded(UUID eventId, Instant occurredAt, long paymentId, long bookingId, long userId,
                               BigDecimal amount, PaymentMethod method, String providerReference)
        implements IntegrationEvent {

    @Override
    public String aggregateKey() {
        return "booking-" + bookingId;
    }
}
