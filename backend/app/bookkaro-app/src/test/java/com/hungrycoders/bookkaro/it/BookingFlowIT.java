package com.hungrycoders.bookkaro.it;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The happy path and its tricky edges, end to end through HTTP + events + database. */
class BookingFlowIT extends IntegrationTest {

    @Test
    void customerHoldsPaysAndGetsATicket() throws Exception {
        var show = fixtures.newShow();
        String token = fixtures.customerToken();
        String body = "{\"showId\":%d,\"seatIds\":%s,\"couponCode\":\"\"}".formatted(show.showId(), show.seats(5, 2));
        String key = UUID.randomUUID().toString();

        // 1. hold
        var hold = postAs(token, "/api/v1/bookings", body, "Idempotency-Key", key)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING_PAYMENT"))
                .andExpect(jsonPath("$.seats.length()").value(2))
                .andExpect(jsonPath("$.price.subtotal").value(600.0))      // 2 x PRIME 300
                .andExpect(jsonPath("$.price.total").value(670.8));        // + 60 fee + 10.80 GST
        long bookingId = readLong(hold, "$.id");

        // 2. a retry with the SAME Idempotency-Key returns the SAME booking
        postAs(token, "/api/v1/bookings", body, "Idempotency-Key", key)
                .andExpect(jsonPath("$.id").value(bookingId));
        // ...and reusing the key for a DIFFERENT request is rejected
        postAs(token, "/api/v1/bookings", body.replace("\"\"", "\"FIRST50\""), "Idempotency-Key", key)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));

        // 3. declined card keeps the hold
        postAs(token, "/api/v1/payments", "{\"bookingId\":%d,\"method\":\"CARD\",\"cardNumber\":\"4000000000000002\"}".formatted(bookingId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("FAILED"));
        getAs(token, "/api/v1/bookings/" + bookingId).andExpect(jsonPath("$.status").value("PENDING_PAYMENT"));

        // 4. UPI succeeds -> booking confirmed asynchronously (saga via outbox events)
        postAs(token, "/api/v1/payments", "{\"bookingId\":%d,\"method\":\"UPI\",\"upiId\":\"success@bookkaro\"}".formatted(bookingId))
                .andExpect(jsonPath("$.status").value("SUCCEEDED"));
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                getAs(token, "/api/v1/bookings/" + bookingId).andExpect(jsonPath("$.status").value("CONFIRMED")));

        // 5. the seats are sold and the customer was notified
        getAs(null, "/api/v1/shows/" + show.showId() + "/seat-map")
                .andExpect(jsonPath("$.rows[1].seats[0].status").value("BOOKED"))
                .andExpect(jsonPath("$.rows[0].seats[0].status").value("AVAILABLE"));
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            String inbox = getAs(token, "/api/v1/notifications").andReturn().getResponse().getContentAsString();
            assertThat(inbox).contains("Booking confirmed").contains("Payment failed");
        });

        // 6. cancel -> refund issued by the payment module
        postAs(token, "/api/v1/bookings/" + bookingId + "/cancel", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                getAs(token, "/api/v1/payments?bookingId=" + bookingId)
                        .andExpect(jsonPath("$[?(@.status == 'REFUNDED')]").isNotEmpty()));
        getAs(null, "/api/v1/shows/" + show.showId() + "/seat-map")
                .andExpect(jsonPath("$.rows[1].seats[0].status").value("AVAILABLE"));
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
    void cannotPayForSomeoneElsesBooking() throws Exception {
        var show = fixtures.newShow();
        String alice = fixtures.customerToken();
        String bob = fixtures.customerToken();
        long bookingId = readLong(postAs(alice, "/api/v1/bookings",
                "{\"showId\":%d,\"seatIds\":%s}".formatted(show.showId(), show.seats(0, 1))), "$.id");

        getAs(bob, "/api/v1/bookings/" + bookingId).andExpect(status().isNotFound());
        postAs(bob, "/api/v1/payments", "{\"bookingId\":%d,\"method\":\"UPI\",\"upiId\":\"success@bookkaro\"}".formatted(bookingId))
                .andExpect(status().isNotFound());
    }
}
