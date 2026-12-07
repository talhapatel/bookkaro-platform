package com.hungrycoders.bookkaro.booking.service;

import com.hungrycoders.bookkaro.booking.dto.BookingViews;
import com.hungrycoders.bookkaro.contracts.booking.BookingCommands;
import com.hungrycoders.bookkaro.booking.dto.BookingViews.BookingView;
import com.hungrycoders.bookkaro.booking.dto.BookingViews.SeatLine;
import com.hungrycoders.bookkaro.booking.rules.BestSeatFinder;
import com.hungrycoders.bookkaro.booking.entity.ShowSeat;
import com.hungrycoders.bookkaro.booking.repository.ShowSeatRepository;
import com.hungrycoders.bookkaro.contracts.catalog.SeatCategory;
import com.hungrycoders.bookkaro.common.error.BookKaroException;
import com.hungrycoders.bookkaro.common.error.ErrorCode;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.List;
import java.util.Locale;

/**
 * Implements the {@link BookingCommands} port by REUSING {@link BookingService} - no second copy of the
 * booking rules. It only adds "pick the best seats for me", which the seat-map screen does not need.
 */
@Service
class BookingCommandService implements BookingCommands {

    private final BookingService bookingService;
    private final ShowSeatRepository seats;
    private final Clock clock;

    BookingCommandService(BookingService bookingService, ShowSeatRepository seats, Clock clock) {
        this.bookingService = bookingService;
        this.seats = seats;
        this.clock = clock;
    }

    @Override
    public HeldBooking holdBestSeats(long userId, long showId, int count, String category) {
        if (count < 1 || count > BookingService.MAX_SEATS_PER_BOOKING) {
            throw BookKaroException.badRequest("You can book 1 to " + BookingService.MAX_SEATS_PER_BOOKING + " seats");
        }
        SeatCategory wanted = parseCategory(category);
        // Another customer may grab "our" seats between choosing and holding. Choose again once, then give up.
        for (int attempt = 1; ; attempt++) {
            List<Long> seatIds = chooseSeats(showId, count, wanted);
            try {
                return toHeld(bookingService.hold(userId, showId, seatIds, null));
            } catch (BookKaroException e) {
                if (e.code() != ErrorCode.SEATS_UNAVAILABLE || attempt == 2) throw e;
            }
        }
    }

    @Override
    public CancellationQuote quoteCancellation(long userId, long bookingId) {
        BookingView booking = bookingService.get(userId, bookingId, false);
        var quote = bookingService.refundQuote(userId, bookingId);
        return new CancellationQuote(booking.id(), booking.bookingRef(), booking.movieTitle(), quote.cancellable(),
                quote.amount(), quote.message());
    }

    @Override
    public CancellationQuote cancel(long userId, long bookingId) {
        BookingView booking = bookingService.cancel(userId, bookingId);
        return new CancellationQuote(booking.id(), booking.bookingRef(), booking.movieTitle(), true,
                booking.refundAmount(), "Booking " + booking.bookingRef() + " is " + booking.status());
    }

    private List<Long> chooseSeats(long showId, int count, SeatCategory wanted) {
        List<ShowSeat> all = seats.findByShowIdOrderByRowLabelAscSeatNumberAsc(showId);
        if (all.isEmpty()) {
            // Unknown show, or a brand-new one whose seats are still being built from the ShowScheduled event
            throw BookKaroException.conflict("Show " + showId + " is not open for booking (yet). Check the showId or try again shortly.");
        }
        return BestSeatFinder.find(all, count, wanted, clock.instant())
                .map(block -> block.stream().map(ShowSeat::getId).toList())
                .orElseThrow(() -> new BookKaroException(ErrorCode.SEATS_UNAVAILABLE,
                        "No " + count + " seats together" + (wanted == null ? "" : " in " + wanted)
                                + " for this show. Try fewer seats, another category or another show."));
    }

    private static SeatCategory parseCategory(String category) {
        if (category == null || category.isBlank() || category.equalsIgnoreCase("any")) return null;
        try {
            return SeatCategory.valueOf(category.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw BookKaroException.badRequest("Seat category must be CLASSIC, PRIME or RECLINER");
        }
    }

    private static HeldBooking toHeld(BookingView b) {
        List<String> labels = b.seats().stream().map(SeatLine::label).toList();
        String category = b.seats().isEmpty() ? null : b.seats().getFirst().category();
        return new HeldBooking(b.id(), b.bookingRef(), b.movieTitle(), b.venueName(), b.showTime(), labels, category,
                b.price().total(), b.holdExpiresAt());
    }
}
