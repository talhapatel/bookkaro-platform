package com.hungrycoders.bookkaro.booking.service;

import com.hungrycoders.bookkaro.booking.dto.BookingViews;
import com.hungrycoders.bookkaro.contracts.booking.BookingCancelled;
import com.hungrycoders.bookkaro.contracts.booking.BookingConfirmationFailed;
import com.hungrycoders.bookkaro.contracts.booking.BookingConfirmed;
import com.hungrycoders.bookkaro.contracts.booking.BookingExpired;
import com.hungrycoders.bookkaro.booking.dto.BookingViews.BookingView;
import com.hungrycoders.bookkaro.booking.entity.Booking;
import com.hungrycoders.bookkaro.booking.repository.BookingRepository;
import com.hungrycoders.bookkaro.booking.entity.BookingStatus;
import com.hungrycoders.bookkaro.booking.entity.Coupon;
import com.hungrycoders.bookkaro.booking.repository.CouponRepository;
import com.hungrycoders.bookkaro.booking.entity.SeatStatus;
import com.hungrycoders.bookkaro.booking.entity.ShowInfo;
import com.hungrycoders.bookkaro.booking.repository.ShowInfoRepository;
import com.hungrycoders.bookkaro.booking.entity.ShowSeat;
import com.hungrycoders.bookkaro.booking.repository.ShowSeatRepository;
import com.hungrycoders.bookkaro.booking.rules.pricing.PriceBreakdown;
import com.hungrycoders.bookkaro.booking.rules.pricing.PricingEngine;
import com.hungrycoders.bookkaro.booking.rules.refund.RefundPolicy;
import com.hungrycoders.bookkaro.booking.rules.refund.RefundQuote;
import com.hungrycoders.bookkaro.common.error.BookKaroException;
import com.hungrycoders.bookkaro.common.error.ErrorCode;
import com.hungrycoders.bookkaro.common.event.EventPublisher;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

/**
 * Booking use cases. Each public method = one transaction = one business operation.
 *
 * <p>Flow (a choreographed <b>Saga</b> across services):
 * <pre>
 *  1. hold()            seats HELD for N minutes, booking PENDING_PAYMENT
 *  2. payment-service   charges the customer -> PaymentSucceeded / PaymentFailed event
 *  3. confirmPaid()     seats BOOKED, booking CONFIRMED -> BookingConfirmed event -> e-ticket
 *     ...or if the hold expired meanwhile -> BookingConfirmationFailed -> payment refunds (compensation)
 * </pre>
 */
@Service
public class BookingService {

    private static final Logger log = LoggerFactory.getLogger(BookingService.class);
    static final int MAX_SEATS_PER_BOOKING = 10;

    private final BookingRepository bookings;
    private final ShowSeatRepository seats;
    private final ShowInfoRepository showInfos;
    private final CouponRepository coupons;
    private final PricingEngine pricing;
    private final RefundPolicy refundPolicy;
    private final EventPublisher events;
    private final Clock clock;
    private final Duration holdDuration;
    private final MeterRegistry metrics;

    BookingService(BookingRepository bookings, ShowSeatRepository seats, ShowInfoRepository showInfos,
                   CouponRepository coupons, PricingEngine pricing, RefundPolicy refundPolicy, EventPublisher events,
                   Clock clock, @Value("${bookkaro.booking.hold-duration:PT8M}") Duration holdDuration,
                   MeterRegistry metrics) {
        this.bookings = bookings;
        this.seats = seats;
        this.showInfos = showInfos;
        this.coupons = coupons;
        this.pricing = pricing;
        this.refundPolicy = refundPolicy;
        this.events = events;
        this.clock = clock;
        this.holdDuration = holdDuration;
        this.metrics = metrics;
    }

    // ---------------------------------------------------------------- customer commands

    /** Price the selected seats WITHOUT holding them (live bill on the seat-selection screen). */
    @Transactional(readOnly = true)
    public PriceBreakdown preview(long showId, List<Long> seatIds, String couponCode) {
        validateSelection(seatIds);
        List<ShowSeat> selected = seats.findByShowIdAndIdIn(showId, seatIds);
        if (selected.size() != seatIds.size()) throw BookKaroException.badRequest("Unknown seat for this show");
        return pricing.price(selected, findCoupon(couponCode), couponCode);
    }

    /**
     * Step 1 of the saga: hold seats. If ANY seat is no longer available the whole transaction
     * rolls back (booking row + partial seat claims) - all or nothing.
     */
    @Transactional
    public BookingView hold(long userId, long showId, List<Long> seatIds, String couponCode) {
        validateSelection(seatIds);
        ShowInfo show = showInfos.findById(showId)
                .orElseThrow(() -> BookKaroException.notFound("Show", showId));
        if (!show.isBookable(LocalDateTime.now(clock))) {
            throw BookKaroException.conflict("This show is no longer open for booking");
        }

        Instant now = clock.instant();
        Booking booking = bookings.save(Booking.hold(userId, show, now.plus(holdDuration)));

        int claimed = seats.claim(showId, seatIds, booking.getId(), booking.getHoldExpiresAt(), now,
                SeatStatus.AVAILABLE, SeatStatus.HELD);
        if (claimed != seatIds.size()) {
            metrics.counter("bookkaro.booking.holds", "outcome", "seats_unavailable").increment();
            // Throwing rolls back the booking AND the seats we did manage to grab.
            throw new BookKaroException(ErrorCode.SEATS_UNAVAILABLE,
                    "Sorry, some of the selected seats were just booked by someone else. Please pick again.");
        }

        List<ShowSeat> held = seats.findByBookingIdOrderByRowLabelAscSeatNumberAsc(booking.getId());
        PriceBreakdown price = pricing.price(held, findCoupon(couponCode), couponCode);
        booking.attachSeats(held, price);
        metrics.counter("bookkaro.booking.holds", "outcome", "held").increment();
        log.info("Hold {} user={} show={} seats={} total={}", booking.getBookingRef(), userId, showId,
                booking.seatLabels(), price.total());
        return BookingView.from(booking);
    }

    @Transactional(readOnly = true)
    public RefundQuote refundQuote(long userId, long bookingId) {
        return refundPolicy.quote(owned(userId, bookingId), LocalDateTime.now(clock));
    }

    @Transactional
    public BookingView cancel(long userId, long bookingId) {
        Booking booking = owned(userId, bookingId);
        RefundQuote quote = refundPolicy.quote(booking, LocalDateTime.now(clock));
        if (!quote.cancellable()) throw BookKaroException.conflict(quote.message());
        cancelAndRelease(booking, quote.amount(), "Cancelled by customer");
        return BookingView.from(booking);
    }

    @Transactional(readOnly = true)
    public BookingView get(long userId, long bookingId, boolean isAdmin) {
        Booking booking = isAdmin
                ? bookings.findById(bookingId).orElseThrow(() -> BookKaroException.notFound("Booking", bookingId))
                : owned(userId, bookingId);
        return BookingView.from(booking);
    }

    @Transactional(readOnly = true)
    public List<BookingView> myBookings(long userId) {
        return bookings.findByUserIdOrderByCreatedAtDesc(userId, PageRequest.of(0, 50)).stream()
                .map(BookingView::from).toList();
    }

    // ---------------------------------------------------------------- saga steps (called by event listeners)

    /** PaymentSucceeded -> confirm, or start compensation if we can no longer honour the booking. */
    @Transactional
    public void confirmPaid(long bookingId, long paymentId) {
        Booking booking = bookings.findById(bookingId).orElseThrow(() -> BookKaroException.notFound("Booking", bookingId));
        if (booking.getStatus() == BookingStatus.CONFIRMED && Long.valueOf(paymentId).equals(booking.getPaymentId())) {
            return; // duplicate delivery of the same payment - already done
        }
        boolean stillHeld = booking.getStatus() == BookingStatus.PENDING_PAYMENT
                && seats.markBooked(bookingId, SeatStatus.HELD, SeatStatus.BOOKED) == booking.getSeats().size();
        if (!stillHeld) {
            // Compensation: money was taken but we cannot give the seats. Undo partial work and ask payment to refund.
            log.warn("Booking {} could not be confirmed (status {}), requesting refund", booking.getBookingRef(),
                    booking.getStatus());
            if (booking.getStatus() == BookingStatus.PENDING_PAYMENT) {
                cancelAndRelease(booking, booking.getTotal(), "Seat hold expired before payment completed");
            }
            events.publish(new BookingConfirmationFailed(UUID.randomUUID(), clock.instant(), bookingId,
                    booking.getUserId(), paymentId, "Seat hold expired before payment completed"));
            return;
        }
        booking.confirm(paymentId, clock.instant());
        metrics.summary("bookkaro.booking.confirmed.amount", "venue", booking.getVenueName())
                .record(booking.getTotal().doubleValue());
        events.publish(new BookingConfirmed(UUID.randomUUID(), clock.instant(), booking.getId(),
                booking.getBookingRef(), booking.getUserId(), booking.getShowId(), booking.getMovieTitle(),
                booking.getVenueName(), booking.getShowTime(), booking.seatLabels(), booking.getTotal()));
        log.info("Booking {} CONFIRMED with payment {}", booking.getBookingRef(), paymentId);
    }

    /** Scheduler: give expired holds back to other customers. */
    @Transactional
    public int expireHolds(int batchSize) {
        var expired = bookings.findByStatusAndHoldExpiresAtBefore(BookingStatus.PENDING_PAYMENT, clock.instant(),
                Limit.of(batchSize));
        for (Booking booking : expired) {
            booking.expire();
            seats.release(booking.getId(), SeatStatus.AVAILABLE);
            events.publish(new BookingExpired(UUID.randomUUID(), clock.instant(), booking.getId(),
                    booking.getBookingRef(), booking.getUserId()));
        }
        if (!expired.isEmpty()) log.info("Released {} expired seat holds", expired.size());
        return expired.size();
    }

    /** The cinema cancelled the show: cancel every booking with a FULL refund (including fees). */
    @Transactional
    public void cancelAllForShow(long showId, String reason) {
        showInfos.findById(showId).ifPresent(ShowInfo::markCancelled);
        var affected = bookings.findByShowIdAndStatusIn(showId,
                List.of(BookingStatus.PENDING_PAYMENT, BookingStatus.CONFIRMED));
        for (Booking booking : affected) {
            BigDecimal refund = booking.getStatus() == BookingStatus.CONFIRMED ? booking.getTotal() : BigDecimal.ZERO;
            cancelAndRelease(booking, refund, "Show cancelled by cinema: " + reason);
        }
        log.info("Show {} cancelled - {} bookings cancelled", showId, affected.size());
    }

    // ---------------------------------------------------------------- helpers

    private void cancelAndRelease(Booking booking, BigDecimal refund, String reason) {
        boolean wasPaid = booking.getStatus() == BookingStatus.CONFIRMED;
        booking.cancel(refund, reason, clock.instant());
        seats.release(booking.getId(), SeatStatus.AVAILABLE);
        events.publish(new BookingCancelled(UUID.randomUUID(), clock.instant(), booking.getId(),
                booking.getBookingRef(), booking.getUserId(), wasPaid, refund, reason));
    }

    private Booking owned(long userId, long bookingId) {
        // 404 (not 403) for someone else's booking: don't even reveal that it exists.
        return bookings.findByIdAndUserId(bookingId, userId)
                .orElseThrow(() -> BookKaroException.notFound("Booking", bookingId));
    }

    private Coupon findCoupon(String code) {
        return code == null || code.isBlank() ? null : coupons.findById(code.trim().toUpperCase()).orElse(null);
    }

    private static void validateSelection(List<Long> seatIds) {
        if (seatIds == null || seatIds.isEmpty()) throw BookKaroException.badRequest("Select at least one seat");
        if (seatIds.size() > MAX_SEATS_PER_BOOKING) {
            throw BookKaroException.badRequest("You can book at most " + MAX_SEATS_PER_BOOKING + " seats at a time");
        }
        if (new HashSet<>(seatIds).size() != seatIds.size()) throw BookKaroException.badRequest("Duplicate seat selected");
    }
}
