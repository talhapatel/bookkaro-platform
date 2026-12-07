package com.hungrycoders.bookkaro.it;

import com.hungrycoders.bookkaro.contracts.booking.BookingCancelled;
import com.hungrycoders.bookkaro.contracts.booking.BookingConfirmationFailed;
import com.hungrycoders.bookkaro.contracts.payment.PaymentFailed;
import com.hungrycoders.bookkaro.contracts.payment.PaymentRefunded;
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
 * payment-service's side of the booking saga, with booking-service replaced by {@link FakeBookingService}:
 * charge -> PaymentSucceeded / PaymentFailed events; BookingCancelled -> refund -> PaymentRefunded.
 */
class PaymentFlowIT extends IntegrationTest {

    @Autowired
    FakeBookingService bookings;

    @Test
    void declinedCardThenUpiThenRefundWhenTheCustomerCancels() throws Exception {
        String token = customerToken();
        long bookingId = bookings.newBooking(userIdOf(token), "670.80", false);

        postAs(token, "/api/v1/payments", "{\"bookingId\":%d,\"method\":\"CARD\",\"cardNumber\":\"4000000000000002\"}".formatted(bookingId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("FAILED"));
        assertThat(publishedEvents(PaymentFailed.class)).anyMatch(json -> json.contains("\"bookingId\":" + bookingId));

        postAs(token, "/api/v1/payments", "{\"bookingId\":%d,\"method\":\"UPI\",\"upiId\":\"success@bookkaro\"}".formatted(bookingId))
                .andExpect(jsonPath("$.status").value("SUCCEEDED"))
                .andExpect(jsonPath("$.amount").value(670.8));     // the amount comes from booking-service, never from the browser
        assertThat(publishedEvents(PaymentSucceeded.class)).anyMatch(json -> json.contains("\"bookingId\":" + bookingId));

        // booking-service: "customer cancelled, refund Rs 335.40"
        receive(new BookingCancelled(UUID.randomUUID(), Instant.now(), bookingId, "BK" + bookingId, userIdOf(token), true,
                new BigDecimal("335.40"), "Cancelled by customer"));
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                getAs(token, "/api/v1/payments?bookingId=" + bookingId)
                        .andExpect(jsonPath("$[?(@.status == 'REFUNDED')]").isNotEmpty()));
        assertThat(publishedEvents(PaymentRefunded.class)).anyMatch(json -> json.contains("\"bookingId\":" + bookingId));
    }

    @Test
    void lateConfirmationFailureIsCompensatedWithAFullRefund() throws Exception {
        String token = customerToken();
        long bookingId = bookings.newBooking(userIdOf(token), "400.00", false);
        long paymentId = readLong(postAs(token, "/api/v1/payments",
                "{\"bookingId\":%d,\"method\":\"UPI\",\"upiId\":\"success@bookkaro\"}".formatted(bookingId)), "$.id");

        // the hold expired a split second before the payment arrived -> booking-service could not confirm
        receive(new BookingConfirmationFailed(UUID.randomUUID(), Instant.now(), bookingId, userIdOf(token), paymentId,
                "Hold expired before payment"));
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                getAs(token, "/api/v1/payments?bookingId=" + bookingId).andExpect(jsonPath("$[0].status").value("REFUNDED")));
    }

    @Test
    void expiredHoldsAndOtherPeoplesBookingsCannotBePaid() throws Exception {
        String token = customerToken();
        long expired = bookings.newBooking(userIdOf(token), "200.00", true);
        postAs(token, "/api/v1/payments", "{\"bookingId\":%d,\"method\":\"UPI\",\"upiId\":\"success@bookkaro\"}".formatted(expired))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("HOLD_EXPIRED"));

        long alices = bookings.newBooking(userIdOf(customerToken()), "200.00", false);
        postAs(token, "/api/v1/payments", "{\"bookingId\":%d,\"method\":\"UPI\",\"upiId\":\"success@bookkaro\"}".formatted(alices))
                .andExpect(status().isNotFound());
    }
}
