package com.hungrycoders.bookkaro.it;

import com.hungrycoders.bookkaro.contracts.booking.BookingCancelled;
import com.hungrycoders.bookkaro.contracts.booking.BookingConfirmed;
import com.hungrycoders.bookkaro.contracts.payment.PaymentFailed;
import com.hungrycoders.bookkaro.contracts.payment.PaymentMethod;
import com.hungrycoders.bookkaro.contracts.payment.PaymentSucceeded;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * booking-service's part of the saga: hold, PaymentSucceeded, CONFIRMED, cancel, BookingCancelled with the
 * refund amount. payment-service events are simulated with {@link #receive}.
 */
class BookingFlowIT extends IntegrationTest {

    @Autowired
    BookingFixtures fixtures;

    @Test
    void holdThenPaymentEventConfirmsThenCancelAsksForARefund() throws Exception {
        var show = fixtures.newShow();
        String token = customerToken();
        long userId = userIdOf(token);
        String body = "{\"showId\":%d,\"seatIds\":%s,\"couponCode\":\"\"}".formatted(show.showId(), show.seats(5, 2));
        String key = UUID.randomUUID().toString();

        // hold
        var hold = postAs(token, "/api/v1/bookings", body, "Idempotency-Key", key)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING_PAYMENT"))
                .andExpect(jsonPath("$.seats.length()").value(2))
                .andExpect(jsonPath("$.price.subtotal").value(600.0))      // 2 x PRIME 300
                .andExpect(jsonPath("$.price.total").value(670.8));        // + 60 fee + 10.80 GST
        long bookingId = readLong(hold, "$.id");

        // a retry with the same Idempotency-Key returns the same booking
        postAs(token, "/api/v1/bookings", body, "Idempotency-Key", key).andExpect(jsonPath("$.id").value(bookingId));
        // reusing the key for a different request is rejected
        postAs(token, "/api/v1/bookings", body.replace("\"\"", "\"FIRST50\""), "Idempotency-Key", key)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));

        // a declined card keeps the hold
        receive(new PaymentFailed(UUID.randomUUID(), Instant.now(), 1L, bookingId, userId, new BigDecimal("670.80"), "declined"));
        getAs(token, "/api/v1/bookings/" + bookingId).andExpect(jsonPath("$.status").value("PENDING_PAYMENT"));

        // a successful payment confirms the booking and publishes BookingConfirmed
        receive(new PaymentSucceeded(UUID.randomUUID(), Instant.now(), 2L, bookingId, userId, new BigDecimal("670.80"),
                PaymentMethod.UPI, "upi-ref"));
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                getAs(token, "/api/v1/bookings/" + bookingId).andExpect(jsonPath("$.status").value("CONFIRMED")));
        assertThat(publishedEvents(BookingConfirmed.class)).anyMatch(json -> json.contains("\"bookingId\":" + bookingId));
        getAs(null, "/api/v1/seat-maps/" + show.showId())
                .andExpect(jsonPath("$.rows[1].seats[0].status").value("BOOKED"))
                .andExpect(jsonPath("$.rows[0].seats[0].status").value("AVAILABLE"));

        // cancel: seats released, BookingCancelled carries the refund amount
        postAs(token, "/api/v1/bookings/" + bookingId + "/cancel", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        assertThat(publishedEvents(BookingCancelled.class))
                .anyMatch(json -> json.contains("\"bookingId\":" + bookingId) && json.contains("\"wasPaid\":true"));
        getAs(null, "/api/v1/seat-maps/" + show.showId()).andExpect(jsonPath("$.rows[1].seats[0].status").value("AVAILABLE"));
    }

    @Test
    void duplicatePaymentEventsConfirmOnlyOnce() throws Exception {
        var show = fixtures.newShow();
        String token = customerToken();
        long bookingId = readLong(postAs(token, "/api/v1/bookings",
                "{\"showId\":%d,\"seatIds\":%s}".formatted(show.showId(), show.seats(0, 1))), "$.id");

        // redelivery of the same event (same eventId)
        var paid = new PaymentSucceeded(UUID.randomUUID(), Instant.now(), 3L, bookingId, userIdOf(token),
                new BigDecimal("200"), PaymentMethod.CARD, "card-ref");
        receive(paid);
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                getAs(token, "/api/v1/bookings/" + bookingId).andExpect(jsonPath("$.status").value("CONFIRMED")));
        redeliver(paid);
        assertThat(publishedEvents(BookingConfirmed.class).stream()
                .filter(json -> json.contains("\"bookingId\":" + bookingId)).count()).isEqualTo(1);
    }

    @Test
    void couponIsAppliedToTicketsOnly() throws Exception {
        var show = fixtures.newShow();
        postAs(null, "/api/v1/bookings/price-preview",
                "{\"showId\":%d,\"seatIds\":%s,\"couponCode\":\"NOPE\"}".formatted(show.showId(), show.seats(0, 2)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subtotal").value(400.0))
                .andExpect(jsonPath("$.discount").value(0.0))
                .andExpect(jsonPath("$.couponMessage").value(org.hamcrest.Matchers.containsString("invalid")));
    }

    @Test
    void customersSeeOnlyTheirOwnBookings() throws Exception {
        var show = fixtures.newShow();
        String alice = customerToken();
        long bookingId = readLong(postAs(alice, "/api/v1/bookings",
                "{\"showId\":%d,\"seatIds\":%s}".formatted(show.showId(), show.seats(0, 1))), "$.id");

        getAs(customerToken(), "/api/v1/bookings/" + bookingId).andExpect(status().isNotFound());
        getAs(alice, "/api/v1/bookings/" + bookingId).andExpect(status().isOk());
    }
}
