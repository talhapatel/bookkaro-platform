package com.hungrycoders.bookkaro.it;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The cinema cancels a show: every booking is cancelled and FULLY refunded (choreographed saga). */
class ShowCancellationIT extends IntegrationTest {

    @Test
    void cancellingAShowRefundsEveryCustomerInFull() throws Exception {
        var show = fixtures.newShow();
        String customer = fixtures.customerToken();
        var hold = postAs(customer, "/api/v1/bookings",
                "{\"showId\":%d,\"seatIds\":%s}".formatted(show.showId(), show.seats(0, 3)));
        long bookingId = readLong(hold, "$.id");
        double total = ((Number) read(hold, "$.price.total")).doubleValue();
        postAs(customer, "/api/v1/payments", "{\"bookingId\":%d,\"method\":\"UPI\",\"upiId\":\"success@bookkaro\"}".formatted(bookingId));
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                getAs(customer, "/api/v1/bookings/" + bookingId).andExpect(jsonPath("$.status").value("CONFIRMED")));

        postAs(fixtures.adminToken(), "/api/v1/admin/shows/" + show.showId() + "/cancel", "{\"reason\":\"Projector failure\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            getAs(customer, "/api/v1/bookings/" + bookingId)
                    .andExpect(jsonPath("$.status").value("CANCELLED"))
                    .andExpect(jsonPath("$.refundAmount").value(total));
            getAs(customer, "/api/v1/payments?bookingId=" + bookingId)
                    .andExpect(jsonPath("$[0].status").value("REFUNDED"));
        });
        // and nobody can book the cancelled show any more
        postAs(fixtures.customerToken(), "/api/v1/bookings", "{\"showId\":%d,\"seatIds\":%s}".formatted(show.showId(), show.seats(5, 1)))
                .andExpect(status().isConflict());
    }
}
