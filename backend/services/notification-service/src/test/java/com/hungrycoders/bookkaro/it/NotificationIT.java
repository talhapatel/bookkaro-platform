package com.hungrycoders.bookkaro.it;

import com.hungrycoders.bookkaro.contracts.booking.BookingConfirmed;
import com.hungrycoders.bookkaro.contracts.identity.UserRegistered;
import com.hungrycoders.bookkaro.contracts.payment.PaymentFailed;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

/**
 * notification-service only LISTENS: events from identity, booking and payment become messages in the customer's
 * inbox. Nobody calls it to "send an email" - that is what makes it so loosely coupled.
 */
class NotificationIT extends IntegrationTest {

    @Test
    void eventsFromOtherServicesBecomeInboxMessagesExactlyOnce() throws Exception {
        String token = customerToken();
        long userId = userIdOf(token);

        receive(UserRegistered.of(userId, "Asha", "asha@it.bookkaro.dev"));
        var confirmed = new BookingConfirmed(UUID.randomUUID(), Instant.now(), 77L, "BK77", userId, 5L, "RRR", "Cineverse",
                LocalDateTime.now().plusDays(1), List.of("B1", "B2"), new BigDecimal("670.80"));
        receive(confirmed);
        redeliver(confirmed);   // Kafka may deliver the same event twice -> still ONE message
        receive(new PaymentFailed(UUID.randomUUID(), Instant.now(), 3L, 77L, userId, new BigDecimal("670.80"), "declined"));

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                getAs(token, "/api/v1/notifications")
                        .andExpect(jsonPath("$.items.length()").value(3))
                        .andExpect(jsonPath("$.items[?(@.title == 'Booking confirmed - BK77')]").isNotEmpty())
                        .andExpect(jsonPath("$.items[?(@.title =~ /Welcome.*/)]").isNotEmpty()));
    }
}
