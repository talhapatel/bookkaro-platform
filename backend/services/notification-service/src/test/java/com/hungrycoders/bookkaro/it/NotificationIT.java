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
import com.hungrycoders.bookkaro.contracts.assistant.PolicyEmbeddingFinished;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

/** Events from identity, booking and payment end up as messages in the user's inbox. */
class NotificationIT extends IntegrationTest {

    @Test
    void eventsFromOtherServicesBecomeInboxMessagesExactlyOnce() throws Exception {
        String token = customerToken();
        long userId = userIdOf(token);

        receive(UserRegistered.of(userId, "Asha", "asha@it.bookkaro.dev"));
        var confirmed = new BookingConfirmed(UUID.randomUUID(), Instant.now(), 77L, "BK77", userId, 5L, "RRR", "Cineverse",
                LocalDateTime.now().plusDays(1), List.of("B1", "B2"), new BigDecimal("670.80"));
        var embedded = new PolicyEmbeddingFinished(UUID.randomUUID(), Instant.now(), "refunds", userId, true);
        receive(embedded);
        redeliver(embedded);
        receive(confirmed);
        redeliver(confirmed);   // duplicate delivery still produces one message
        receive(new PaymentFailed(UUID.randomUUID(), Instant.now(), 3L, 77L, userId, new BigDecimal("670.80"), "declined"));

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                getAs(token, "/api/v1/notifications")
                        .andExpect(jsonPath("$.items.length()").value(4))
                        .andExpect(jsonPath("$.items[?(@.title == 'Policy embedded')]").isNotEmpty())
                        .andExpect(jsonPath("$.items[?(@.title == 'Booking confirmed - BK77')]").isNotEmpty())
                        .andExpect(jsonPath("$.items[?(@.title =~ /Welcome.*/)]").isNotEmpty()));
    }

    @Test
    void openStreamReceivesNewNotificationsLive() throws Exception {
        String token = customerToken();
        long userId = userIdOf(token);

        // 1. client opens the stream (async request)
        var stream = getAs(token, "/api/v1/notifications/stream")
                .andExpect(request().asyncStarted())
                .andReturn().getResponse();
        assertThat(stream.getContentType()).startsWith("text/event-stream");

        // 2. a Kafka event is saved and pushed to the open stream
        receive(new PaymentFailed(UUID.randomUUID(), Instant.now(), 9L, 99L, userId, new BigDecimal("100.00"), "declined"));

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(stream.getContentAsString())
                .contains("event:connected")
                .contains("event:notification")
                .contains("\"type\":\"PAYMENT_FAILED\""));
    }

    @Test
    void streamNeedsALogin() throws Exception {
        mvc.perform(get("/api/v1/notifications/stream"))
                .andExpect(status().isUnauthorized());
    }
}
