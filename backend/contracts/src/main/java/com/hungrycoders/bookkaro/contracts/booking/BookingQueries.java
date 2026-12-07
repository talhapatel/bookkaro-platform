package com.hungrycoders.bookkaro.contracts.booking;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Read-only questions other services may ask booking-service. */
public interface BookingQueries {

    /** Payment asks: "how much should I charge, and may I?" */
    Optional<PayableBooking> findPayable(long bookingId, long userId);

    /** The AI assistant shows "your recent bookings". */
    List<BookingSummary> recentBookings(long userId, int limit);

    /** The AI assistant answers "are seats still available?" */
    SeatAvailability seatAvailability(long showId);

    record PayableBooking(long bookingId, String bookingRef, long userId, BigDecimal amount, String status,
                          Instant holdExpiresAt) {
        public boolean awaitingPayment() {
            return "PENDING_PAYMENT".equals(status);
        }
    }

    record BookingSummary(long bookingId, String bookingRef, String movieTitle, String venueName,
                          LocalDateTime showTime, List<String> seats, BigDecimal total, String status) {
    }

    record SeatAvailability(long showId, int total, int available, Map<String, Integer> availableByCategory) {
    }
}
