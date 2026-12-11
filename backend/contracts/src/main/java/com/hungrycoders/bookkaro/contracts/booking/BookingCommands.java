package com.hungrycoders.bookkaro.contracts.booking;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Booking write operations available to other services ({@link BookingQueries} has the reads).
 * Used by the assistant, which asks for "the best N seats" and lets booking-service choose them.
 */
public interface BookingCommands {

    /** Holds the best {@code count} adjacent seats. {@code category} (CLASSIC/PRIME/RECLINER) is optional. */
    HeldBooking holdBestSeats(long userId, long showId, int count, String category);

    /** Refund that cancelling would give; changes nothing. */
    CancellationQuote quoteCancellation(long userId, long bookingId);

    /** Cancels a confirmed booking (refund per policy) or releases an unpaid hold. */
    CancellationQuote cancel(long userId, long bookingId);

    /** Request body for hold-best-seats. */
    record HoldRequest(long userId, long showId, int count, String category) {
    }

    record HeldBooking(long bookingId, String bookingRef, String movieTitle, String venueName, LocalDateTime showTime,
                       List<String> seats, String category, BigDecimal total, Instant holdExpiresAt) {
    }

    record CancellationQuote(long bookingId, String bookingRef, String movieTitle, boolean cancellable,
                             BigDecimal refundAmount, String message) {
    }
}
