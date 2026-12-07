package com.hungrycoders.bookkaro.it;

import com.hungrycoders.bookkaro.contracts.booking.BookingCancelled;
import com.hungrycoders.bookkaro.contracts.catalog.ShowCancelled;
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
 * The cinema cancels a show (catalog-service publishes ShowCancelled): every booking is cancelled with a FULL refund,
 * which booking-service announces with BookingCancelled -> payment-service refunds. A choreographed saga.
 */
class ShowCancellationIT extends IntegrationTest {

    @Autowired
    BookingFixtures fixtures;

    @Test
    void cancellingAShowCancelsEveryBookingWithAFullRefund() throws Exception {
        var show = fixtures.newShow();
        String customer = customerToken();
        var hold = postAs(customer, "/api/v1/bookings", "{\"showId\":%d,\"seatIds\":%s}".formatted(show.showId(), show.seats(0, 3)));
        long bookingId = readLong(hold, "$.id");
        double total = ((Number) read(hold, "$.price.total")).doubleValue();
        receive(new PaymentSucceeded(UUID.randomUUID(), Instant.now(), 9L, bookingId, userIdOf(customer),
                BigDecimal.valueOf(total), PaymentMethod.UPI, "ref"));
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                getAs(customer, "/api/v1/bookings/" + bookingId).andExpect(jsonPath("$.status").value("CONFIRMED")));

        receive(ShowCancelled.of(show.showId(), "Projector failure"));

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                getAs(customer, "/api/v1/bookings/" + bookingId)
                        .andExpect(jsonPath("$.status").value("CANCELLED"))
                        .andExpect(jsonPath("$.refundAmount").value(total)));
        assertThat(publishedEvents(BookingCancelled.class)).anyMatch(json -> json.contains("\"bookingId\":" + bookingId));
        // and nobody can book the cancelled show any more
        postAs(customerToken(), "/api/v1/bookings", "{\"showId\":%d,\"seatIds\":%s}".formatted(show.showId(), show.seats(5, 1)))
                .andExpect(status().isConflict());
    }
}
