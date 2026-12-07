package com.hungrycoders.bookkaro.booking.service;

import com.hungrycoders.bookkaro.booking.dto.BookingViews;
import com.hungrycoders.bookkaro.contracts.booking.BookingQueries;
import com.hungrycoders.bookkaro.booking.dto.BookingViews.BookingStats;
import com.hungrycoders.bookkaro.booking.dto.BookingViews.BookingView;
import com.hungrycoders.bookkaro.booking.repository.BookingRepository;
import com.hungrycoders.bookkaro.booking.entity.BookingStatus;
import com.hungrycoders.bookkaro.booking.entity.SeatStatus;
import com.hungrycoders.bookkaro.booking.entity.ShowSeat;
import com.hungrycoders.bookkaro.booking.repository.ShowSeatRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/** Implements the public {@link BookingQueries} port + admin reporting. */
@Service
@Transactional(readOnly = true)
public class BookingQueryService implements BookingQueries {

    private final BookingRepository bookings;
    private final ShowSeatRepository seats;
    private final Clock clock;

    BookingQueryService(BookingRepository bookings, ShowSeatRepository seats, Clock clock) {
        this.bookings = bookings;
        this.seats = seats;
        this.clock = clock;
    }

    @Override
    public Optional<PayableBooking> findPayable(long bookingId, long userId) {
        return bookings.findByIdAndUserId(bookingId, userId)
                .map(b -> new PayableBooking(b.getId(), b.getBookingRef(), b.getUserId(), b.getTotal(),
                        b.getStatus().name(), b.getHoldExpiresAt()));
    }

    @Override
    public List<BookingSummary> recentBookings(long userId, int limit) {
        return bookings.findByUserIdOrderByCreatedAtDesc(userId, PageRequest.of(0, Math.min(limit, 20))).stream()
                .map(b -> new BookingSummary(b.getId(), b.getBookingRef(), b.getMovieTitle(), b.getVenueName(),
                        b.getShowTime(), b.seatLabels(), b.getTotal(), b.getStatus().name()))
                .toList();
    }

    @Override
    public SeatAvailability seatAvailability(long showId) {
        Instant now = clock.instant();
        List<ShowSeat> all = seats.findByShowIdOrderByRowLabelAscSeatNumberAsc(showId);
        Map<String, Integer> byCategory = new TreeMap<>();
        int available = 0;
        for (ShowSeat seat : all) {
            if (seat.effectiveStatus(now) == SeatStatus.AVAILABLE) {
                available++;
                byCategory.merge(seat.getCategory().name(), 1, Integer::sum);
            }
        }
        return new SeatAvailability(showId, all.size(), available, byCategory);
    }

    public BookingStats stats() {
        return new BookingStats(bookings.countByStatus(BookingStatus.CONFIRMED),
                bookings.countByStatus(BookingStatus.PENDING_PAYMENT), bookings.countByStatus(BookingStatus.CANCELLED),
                bookings.countByStatus(BookingStatus.EXPIRED), bookings.sumTotalByStatus(BookingStatus.CONFIRMED));
    }

    public List<BookingView> byStatus(BookingStatus status) {
        return bookings.findByStatusOrderByCreatedAtDesc(status, PageRequest.of(0, 100)).stream()
                .map(BookingView::from).toList();
    }
}
