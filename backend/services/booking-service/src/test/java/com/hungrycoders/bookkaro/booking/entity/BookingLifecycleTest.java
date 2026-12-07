package com.hungrycoders.bookkaro.booking.entity;

import com.hungrycoders.bookkaro.booking.rules.refund.RefundQuote;
import com.hungrycoders.bookkaro.common.error.BookKaroException;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Constructor;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The booking state machine and the refund policy, tested without Spring or a database. */
class BookingLifecycleTest {

    private static final LocalDateTime SHOW_TIME = LocalDateTime.of(2026, 12, 10, 20, 0);

    private static Booking newBooking() {
        var show = new ShowInfo(7, "Test Movie", "Test Cinema", "Pune", "Audi 1", SHOW_TIME);
        Booking booking = Booking.hold(42, show, Instant.parse("2026-12-07T10:08:00Z"));
        booking.attachSeats(java.util.List.of(), new com.hungrycoders.bookkaro.booking.rules.pricing.PriceBreakdown(
                new BigDecimal("400"), new BigDecimal("60"), new BigDecimal("10.80"), new BigDecimal("100"),
                new BigDecimal("370.80"), "FLAT100", null));
        return booking;
    }

    private static RefundQuote quoteAt(Booking booking, LocalDateTime now) throws Exception {
        Constructor<?> ctor = Class.forName("com.hungrycoders.bookkaro.booking.rules.refund.TieredRefundPolicy")
                .getDeclaredConstructor();
        ctor.setAccessible(true);
        var policy = (com.hungrycoders.bookkaro.booking.rules.refund.RefundPolicy) ctor.newInstance();
        return policy.quote(booking, now);
    }

    @Test
    void referenceLooksLikeATicketId() {
        assertThat(newBooking().getBookingRef()).matches("BK[A-Z2-9]{8}");
    }

    @Test
    void confirmedBookingCannotExpire() {
        Booking booking = newBooking();
        booking.confirm(99, Instant.now());

        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThatThrownBy(booking::expire).isInstanceOf(BookKaroException.class).hasMessageContaining("cannot become");
    }

    @Test
    void expiredBookingCannotBeConfirmed() {
        Booking booking = newBooking();
        booking.expire();

        assertThatThrownBy(() -> booking.confirm(1, Instant.now())).isInstanceOf(BookKaroException.class);
    }

    @Test
    void fullRefundOfTicketsAfterDiscountWhenCancelledADayEarly() throws Exception {
        Booking booking = newBooking();
        booking.confirm(1, Instant.now());

        RefundQuote quote = quoteAt(booking, SHOW_TIME.minusHours(30));

        assertThat(quote.cancellable()).isTrue();
        assertThat(quote.percent()).isEqualTo(100);
        assertThat(quote.amount()).isEqualByComparingTo("300"); // 400 tickets - 100 coupon; fees not refunded
    }

    @Test
    void halfRefundBetweenFourAndTwentyFourHours() throws Exception {
        Booking booking = newBooking();
        booking.confirm(1, Instant.now());

        assertThat(quoteAt(booking, SHOW_TIME.minusHours(5)).amount()).isEqualByComparingTo("150");
    }

    @Test
    void noCancellationInTheLastFourHours() throws Exception {
        Booking booking = newBooking();
        booking.confirm(1, Instant.now());

        assertThat(quoteAt(booking, SHOW_TIME.minusHours(2)).cancellable()).isFalse();
    }
}
