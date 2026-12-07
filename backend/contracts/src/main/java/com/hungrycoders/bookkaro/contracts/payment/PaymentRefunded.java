package com.hungrycoders.bookkaro.contracts.payment;

import com.hungrycoders.bookkaro.common.event.IntegrationEvent;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Money returned to the customer (cancellation or compensation). */
public record PaymentRefunded(UUID eventId, Instant occurredAt, long paymentId, long bookingId, long userId,
                              BigDecimal amount, String reason)
        implements IntegrationEvent {

    @Override
    public String aggregateKey() {
        return "booking-" + bookingId;
    }
}
