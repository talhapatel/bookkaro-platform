package com.hungrycoders.bookkaro.booking.controller;

import com.hungrycoders.bookkaro.booking.service.BookingService;
import com.hungrycoders.bookkaro.booking.dto.BookingViews.BookingView;
import com.hungrycoders.bookkaro.booking.dto.BookingViews.OfferView;
import com.hungrycoders.bookkaro.booking.dto.BookingViews.SeatMapView;
import com.hungrycoders.bookkaro.booking.service.OfferService;
import com.hungrycoders.bookkaro.booking.service.SeatMapService;
import com.hungrycoders.bookkaro.booking.rules.pricing.PriceBreakdown;
import com.hungrycoders.bookkaro.booking.rules.refund.RefundQuote;
import com.hungrycoders.bookkaro.common.idempotency.IdempotencyService;
import com.hungrycoders.bookkaro.common.security.AuthenticatedUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
class BookingController {

    private final BookingService bookings;
    private final SeatMapService seatMaps;
    private final OfferService offers;
    private final IdempotencyService idempotency;

    BookingController(BookingService bookings, SeatMapService seatMaps, OfferService offers,
                      IdempotencyService idempotency) {
        this.bookings = bookings;
        this.seatMaps = seatMaps;
        this.offers = offers;
        this.idempotency = idempotency;
    }

    /** Public: the live seat layout with AVAILABLE / HELD / BOOKED per seat. */
    @GetMapping("/shows/{showId}/seat-map")
    SeatMapView seatMap(@PathVariable long showId) {
        return seatMaps.seatMap(showId);
    }

    /** Public: live bill while the user is still picking seats. */
    @PostMapping("/bookings/price-preview")
    PriceBreakdown preview(@Valid @RequestBody SeatSelection request) {
        return bookings.preview(request.showId(), request.seatIds(), request.couponCode());
    }

    @GetMapping("/offers")
    List<OfferView> offers() {
        return offers.activeOffers();
    }

    /**
     * Hold seats. Send a fresh {@code Idempotency-Key} (UUID) per click: a retried request returns the
     * SAME booking instead of creating a second one.
     */
    @PostMapping("/bookings")
    @ResponseStatus(HttpStatus.CREATED)
    BookingView hold(@AuthenticationPrincipal AuthenticatedUser user,
                     @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
                     @Valid @RequestBody SeatSelection request) {
        return idempotency.execute(user.id(), idempotencyKey, request, BookingView.class,
                () -> bookings.hold(user.id(), request.showId(), request.seatIds(), request.couponCode()));
    }

    @GetMapping("/bookings")
    List<BookingView> myBookings(@AuthenticationPrincipal AuthenticatedUser user) {
        return bookings.myBookings(user.id());
    }

    @GetMapping("/bookings/{id}")
    BookingView booking(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long id) {
        return bookings.get(user.id(), id, user.isAdmin());
    }

    @GetMapping("/bookings/{id}/refund-quote")
    RefundQuote refundQuote(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long id) {
        return bookings.refundQuote(user.id(), id);
    }

    @PostMapping("/bookings/{id}/cancel")
    BookingView cancel(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long id) {
        return bookings.cancel(user.id(), id);
    }

    record SeatSelection(@NotNull Long showId, @NotEmpty @Size(max = 10) List<Long> seatIds,
                         @Size(max = 20) String couponCode) {
    }
}
