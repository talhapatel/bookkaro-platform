package com.hungrycoders.bookkaro.contracts.booking;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Write operations other services may ask booking-service to do (the "command" side of the port,
 * {@link BookingQueries} is the "query" side - a light <b>CQRS</b> split).
 *
 * <p>Used by the AI assistant: a chatbot cannot click seats, so it asks for "the best N seats" and the
 * booking-service decides which ones. The rules stay in ONE place, whoever the caller is (web, chat, MCP).
 */
public interface BookingCommands {

    /** Holds the best {@code count} seats sitting together. {@code category} (CLASSIC/PRIME/RECLINER) is optional. */
    HeldBooking holdBestSeats(long userId, long showId, int count, String category);

    /** What would cancelling refund? Read-only - nothing changes. */
    CancellationQuote quoteCancellation(long userId, long bookingId);

    /** Cancels a confirmed booking (refund per policy) or releases an unpaid hold. */
    CancellationQuote cancel(long userId, long bookingId);

    /** Body of the hold-best-seats HTTP call. */
    record HoldRequest(long userId, long showId, int count, String category) {
    }

    record HeldBooking(long bookingId, String bookingRef, String movieTitle, String venueName, LocalDateTime showTime,
                       List<String> seats, String category, BigDecimal total, Instant holdExpiresAt) {
    }

    record CancellationQuote(long bookingId, String bookingRef, String movieTitle, boolean cancellable,
                             BigDecimal refundAmount, String message) {
    }
}
