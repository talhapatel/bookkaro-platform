package com.hungrycoders.bookkaro.it;

import com.hungrycoders.bookkaro.common.error.BookKaroException;
import com.hungrycoders.bookkaro.contracts.booking.BookingCommands;
import com.hungrycoders.bookkaro.contracts.booking.BookingQueries;
import com.hungrycoders.bookkaro.contracts.catalog.CatalogQueries;
import com.hungrycoders.bookkaro.contracts.payment.PaymentCommands;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.context.annotation.Primary;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Stands in for catalog-, booking- and payment-service in the assistant's tests. A FAKE: tiny in-memory versions
 * that really behave (holding seats takes them, paying confirms the booking), so the tests read like the real flow.
 * {@code @Primary} wins over the real HTTP clients, so none of those services has to run.
 */
@TestComponent
@Primary
class FakeServices implements CatalogQueries, BookingQueries, BookingCommands, PaymentCommands {

    private static final AtomicLong IDS = new AtomicLong(System.currentTimeMillis() % 1_000_000 * 100);

    private final Map<Long, ShowSnapshot> shows = new ConcurrentHashMap<>();
    private final Map<Long, Booking> bookings = new ConcurrentHashMap<>();
    final List<Long> payments = new java.util.concurrent.CopyOnWriteArrayList<>();

    record Booking(long id, long userId, ShowSnapshot show, List<String> seats, String category, String status) {
        Booking withStatus(String newStatus) {
            return new Booking(id, userId, show, seats, category, newStatus);
        }
    }

    /** A new movie with ONE show tomorrow at 18:00 in a new city. */
    ShowSnapshot newShow() {
        long id = IDS.incrementAndGet();
        LocalDateTime start = LocalDate.now().plusDays(1).atTime(18, 0);
        var show = new ShowSnapshot(id, id, "Movie " + id, "UA", "Hindi", "2D", id, "Cinema " + id, "City" + id,
                "Audi 1", start, start.plusHours(2), "SCHEDULED");
        shows.put(id, show);
        return show;
    }

    Booking booking(long id) {
        return bookings.get(id);
    }

    // ------------------------------------------------------------------ catalog-service
    @Override
    public Optional<ShowSnapshot> findShow(long showId) {
        return Optional.ofNullable(shows.get(showId));
    }

    @Override
    public List<MovieCard> searchMovies(String city, String query, String language, String genre) {
        return shows.values().stream()
                .filter(s -> city == null || s.city().equalsIgnoreCase(city))
                .filter(s -> query == null || s.movieTitle().toLowerCase().contains(query.toLowerCase()))
                .map(s -> new MovieCard(s.movieId(), s.movieTitle(), "UA", 120, List.of("Hindi"), List.of("Drama"), 8.0, "#123456", null))
                .toList();
    }

    @Override
    public List<ShowSnapshot> findShows(String city, Long movieId, LocalDate date) {
        return shows.values().stream()
                .filter(s -> city == null || s.city().equalsIgnoreCase(city))
                .filter(s -> movieId == null || s.movieId() == movieId)
                .filter(s -> date == null || s.startTime().toLocalDate().equals(date))
                .toList();
    }

    @Override
    public List<String> cityNames() {
        return shows.values().stream().map(ShowSnapshot::city).distinct().toList();
    }

    @Override
    public List<String> movieTitles() {
        return shows.values().stream().map(ShowSnapshot::movieTitle).toList();
    }

    // ------------------------------------------------------------------ booking-service
    @Override
    public HeldBooking holdBestSeats(long userId, long showId, int count, String category) {
        var show = findShow(showId).orElseThrow(() -> BookKaroException.notFound("Show", showId));
        String tier = category == null ? "PRIME" : category;
        List<String> seats = new ArrayList<>();
        for (int i = 1; i <= count; i++) seats.add("B" + i);
        long id = IDS.incrementAndGet();
        bookings.put(id, new Booking(id, userId, show, seats, tier, "PENDING_PAYMENT"));
        return new HeldBooking(id, "BK" + id, show.movieTitle(), show.venueName(), show.startTime(), seats, tier,
                new BigDecimal("300").multiply(BigDecimal.valueOf(count)), Instant.now().plusSeconds(480));
    }

    @Override
    public CancellationQuote quoteCancellation(long userId, long bookingId) {
        var booking = owned(userId, bookingId);
        return new CancellationQuote(bookingId, "BK" + bookingId, booking.show().movieTitle(), true, BigDecimal.ZERO, "No refund is due.");
    }

    @Override
    public CancellationQuote cancel(long userId, long bookingId) {
        var booking = owned(userId, bookingId);
        bookings.put(bookingId, booking.withStatus("CANCELLED"));
        return new CancellationQuote(bookingId, "BK" + bookingId, booking.show().movieTitle(), true, BigDecimal.ZERO, "Cancelled");
    }

    @Override
    public Optional<PayableBooking> findPayable(long bookingId, long userId) {
        return Optional.ofNullable(bookings.get(bookingId)).filter(b -> b.userId() == userId)
                .map(b -> new PayableBooking(b.id(), "BK" + b.id(), userId, new BigDecimal("600"), b.status(),
                        Instant.now().plusSeconds(480)));
    }

    @Override
    public List<BookingSummary> recentBookings(long userId, int limit) {
        return bookings.values().stream().filter(b -> b.userId() == userId)
                .map(b -> new BookingSummary(b.id(), "BK" + b.id(), b.show().movieTitle(), b.show().venueName(),
                        b.show().startTime(), b.seats(), new BigDecimal("600"), b.status()))
                .toList();
    }

    @Override
    public SeatAvailability seatAvailability(long showId) {
        return new SeatAvailability(showId, 10, 10, Map.of("PRIME", 5, "CLASSIC", 5));
    }

    // ------------------------------------------------------------------ payment-service
    @Override
    public PaymentOutcome payWithSandboxCard(long userId, long bookingId) {
        var booking = owned(userId, bookingId);
        payments.add(bookingId);
        bookings.put(bookingId, booking.withStatus("CONFIRMED"));   // the real saga does this via Kafka events
        return new PaymentOutcome(payments.size(), true, new BigDecimal("600"), "Payment successful");
    }

    private Booking owned(long userId, long bookingId) {
        return Optional.ofNullable(bookings.get(bookingId)).filter(b -> b.userId() == userId)
                .orElseThrow(() -> BookKaroException.notFound("Booking", bookingId));
    }
}
