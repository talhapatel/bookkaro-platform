package com.hungrycoders.bookkaro.booking.entity;

import java.util.EnumSet;
import java.util.Set;

/**
 * Booking states and the transitions allowed from each.
 * <pre>
 *   PENDING_PAYMENT --paid--> CONFIRMED --cancel--> CANCELLED
 *        |  \--timeout--> EXPIRED
 *        \--cancel/compensation--> CANCELLED
 * </pre>
 */
public enum BookingStatus {
    PENDING_PAYMENT,
    CONFIRMED,
    CANCELLED,
    EXPIRED;

    private Set<BookingStatus> next() {
        return switch (this) {
            case PENDING_PAYMENT -> EnumSet.of(CONFIRMED, CANCELLED, EXPIRED);
            case CONFIRMED -> EnumSet.of(CANCELLED);
            case CANCELLED, EXPIRED -> EnumSet.noneOf(BookingStatus.class);
        };
    }

    public boolean canMoveTo(BookingStatus target) {
        return next().contains(target);
    }
}
