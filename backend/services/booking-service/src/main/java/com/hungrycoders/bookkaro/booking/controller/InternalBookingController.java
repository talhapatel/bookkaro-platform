package com.hungrycoders.bookkaro.booking.controller;

import com.hungrycoders.bookkaro.common.error.BookKaroException;
import com.hungrycoders.bookkaro.contracts.booking.BookingCommands;
import com.hungrycoders.bookkaro.contracts.booking.BookingCommands.CancellationQuote;
import com.hungrycoders.bookkaro.contracts.booking.BookingCommands.HeldBooking;
import com.hungrycoders.bookkaro.contracts.booking.BookingCommands.HoldRequest;
import com.hungrycoders.bookkaro.contracts.booking.BookingQueries;
import com.hungrycoders.bookkaro.contracts.booking.BookingQueries.BookingSummary;
import com.hungrycoders.bookkaro.contracts.booking.BookingQueries.PayableBooking;
import com.hungrycoders.bookkaro.contracts.booking.BookingQueries.SeatAvailability;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * INTERNAL API: what payment-service and assistant-service may ask booking (server side of {@code BookingClient}).
 * The userId comes from the calling service, which already checked the customer's own JWT.
 */
@RestController
@RequestMapping("/internal/v1/bookings")
class InternalBookingController {

    private final BookingQueries queries;
    private final BookingCommands commands;

    InternalBookingController(BookingQueries queries, BookingCommands commands) {
        this.queries = queries;
        this.commands = commands;
    }

    @GetMapping("/{id}/payable")
    PayableBooking payable(@PathVariable long id, @RequestParam long userId) {
        return queries.findPayable(id, userId).orElseThrow(() -> BookKaroException.notFound("Booking", id));
    }

    @GetMapping("/recent")
    List<BookingSummary> recent(@RequestParam long userId, @RequestParam(defaultValue = "5") int limit) {
        return queries.recentBookings(userId, limit);
    }

    @GetMapping("/availability/{showId}")
    SeatAvailability availability(@PathVariable long showId) {
        return queries.seatAvailability(showId);
    }

    @PostMapping("/hold-best-seats")
    HeldBooking holdBestSeats(@RequestBody HoldRequest request) {
        return commands.holdBestSeats(request.userId(), request.showId(), request.count(), request.category());
    }

    @GetMapping("/{id}/cancellation-quote")
    CancellationQuote cancellationQuote(@PathVariable long id, @RequestParam long userId) {
        return commands.quoteCancellation(userId, id);
    }

    @PostMapping("/{id}/cancel")
    CancellationQuote cancel(@PathVariable long id, @RequestParam long userId) {
        return commands.cancel(userId, id);
    }
}
