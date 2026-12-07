package com.hungrycoders.bookkaro.it;

import com.hungrycoders.bookkaro.contracts.booking.BookingQueries;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.context.annotation.Primary;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Stands in for booking-service in payment-service's tests (a "fake": simple, in memory, but it really works).
 * {@code @Primary} wins over the real HTTP {@code BookingClient}, so no booking-service needs to run.
 * Tests create bookings with {@link #newBooking}.
 */
@TestComponent
@Primary
class FakeBookingService implements BookingQueries {

    private static final AtomicLong IDS = new AtomicLong(System.currentTimeMillis() % 1_000_000 * 100);
    private final Map<Long, PayableBooking> bookings = new ConcurrentHashMap<>();

    /** A booking waiting for payment, held for 8 more minutes (or already expired). */
    long newBooking(long userId, String amount, boolean holdExpired) {
        long id = IDS.incrementAndGet();
        Instant expires = Instant.now().plus(holdExpired ? Duration.ofMinutes(-1) : Duration.ofMinutes(8));
        bookings.put(id, new PayableBooking(id, "BK" + id, userId, new BigDecimal(amount), "PENDING_PAYMENT", expires));
        return id;
    }

    @Override
    public Optional<PayableBooking> findPayable(long bookingId, long userId) {
        return Optional.ofNullable(bookings.get(bookingId)).filter(b -> b.userId() == userId);
    }

    @Override
    public List<BookingSummary> recentBookings(long userId, int limit) {
        return List.of();
    }

    @Override
    public SeatAvailability seatAvailability(long showId) {
        throw new UnsupportedOperationException("not used by payment-service");
    }
}
