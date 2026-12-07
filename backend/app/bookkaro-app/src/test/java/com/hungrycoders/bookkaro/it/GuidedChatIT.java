package com.hungrycoders.bookkaro.it;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

/**
 * Booking by chat with NO AI model at all (guided mode, rules only): a multi-turn conversation that
 * remembers the listed shows and asks for what is missing.
 */
class GuidedChatIT extends IntegrationTest {

    @Test
    void findPickSeatsConfirm() throws Exception {
        var show = fixtures.newShow();
        String token = fixtures.customerToken();
        String movie = fixtures.movieTitle(show);

        String found = say(token, "c1", "shows of " + movie + " tomorrow in " + show.city());
        assertThat(found).contains("1. " + movie).contains("\"mode\":\"basic\"").contains("\"showId\":" + show.showId());

        assertThat(say(token, "c1", "book the first one")).contains("How many seats");

        String held = say(token, "c1", "2");
        assertThat(held).contains("I've held your seats").contains("PAY_BOOKING");

        assertThat(say(token, "c1", "yes")).contains("Booked!");
        getAs(token, "/api/v1/bookings").andExpect(jsonPath("$[0].status").value("CONFIRMED"));
    }

    @Test
    void bookInOneSentenceAndAnswerPolicies() throws Exception {
        var show = fixtures.newShow();
        String token = fixtures.customerToken();
        String movie = fixtures.movieTitle(show);

        assertThat(say(token, "c2", "book 3 seats for " + movie + " tomorrow in " + show.city()))
                .contains("I've held your seats").contains("PRIME");
        assertThat(say(token, "c2", "no")).contains("released");

        assertThat(say(token, "c3", "How much refund if I cancel 5 hours before?")).contains("50%");
        assertThat(say(token, "c3", "blah blah")).contains("I can help with");
    }

    private String say(String token, String conversation, String message) throws Exception {
        return postAs(token, "/api/v1/assistant/chat",
                "{\"conversationId\":\"%s\",\"message\":\"%s\"}".formatted(conversation, message))
                .andReturn().getResponse().getContentAsString();
    }
}
