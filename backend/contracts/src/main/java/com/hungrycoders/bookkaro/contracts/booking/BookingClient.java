package com.hungrycoders.bookkaro.contracts.booking;

import com.hungrycoders.bookkaro.common.client.ServiceClient;
import org.springframework.core.ParameterizedTypeReference;

import java.util.List;
import java.util.Optional;

/** HTTP client for booking-service's internal API. Used by payment-service and assistant-service. */
public class BookingClient implements BookingQueries, BookingCommands {

    private final ServiceClient http;

    public BookingClient(ServiceClient http) {
        this.http = http;
    }

    @Override
    public Optional<PayableBooking> findPayable(long bookingId, long userId) {
        return http.find(PayableBooking.class, "/internal/v1/bookings/{id}/payable?userId={userId}", bookingId, userId);
    }

    @Override
    public List<BookingSummary> recentBookings(long userId, int limit) {
        return http.getList(new ParameterizedTypeReference<>() { },
                "/internal/v1/bookings/recent?userId={userId}&limit={limit}", userId, limit);
    }

    @Override
    public SeatAvailability seatAvailability(long showId) {
        return http.get(SeatAvailability.class, "/internal/v1/bookings/availability/{showId}", showId);
    }

    @Override
    public HeldBooking holdBestSeats(long userId, long showId, int count, String category) {
        return http.post(HeldBooking.class, new HoldRequest(userId, showId, count, category),
                "/internal/v1/bookings/hold-best-seats");
    }

    @Override
    public CancellationQuote quoteCancellation(long userId, long bookingId) {
        return http.get(CancellationQuote.class, "/internal/v1/bookings/{id}/cancellation-quote?userId={userId}",
                bookingId, userId);
    }

    @Override
    public CancellationQuote cancel(long userId, long bookingId) {
        return http.post(CancellationQuote.class, null, "/internal/v1/bookings/{id}/cancel?userId={userId}",
                bookingId, userId);
    }
}
