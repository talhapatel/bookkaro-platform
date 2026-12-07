package com.hungrycoders.bookkaro.booking.entity;

import java.util.EnumSet;
import java.util.Set;

/**
 * Booking lifecycle as a tiny <b>state machine</b>. Every status lists where it may go next,
 * so an illegal jump (EXPIRED -> CONFIRMED) is impossible by construction.
 *
 * <pre>
 *   PENDING_PAYMENT --pay ok--> CONFIRMED --cancel--> CANCELLED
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
