package com.hungrycoders.bookkaro.it;

import com.hungrycoders.bookkaro.assistant.tools.BookKaroTools.HoldResult;
import com.hungrycoders.bookkaro.assistant.tools.ToolFindings;
import com.hungrycoders.bookkaro.assistant.tools.ToolsFactory;
import com.hungrycoders.bookkaro.common.security.AuthenticatedUser;
import com.hungrycoders.bookkaro.common.security.JwtTokenService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Booking through the assistant, without an LLM: we call the tool the way the model would, then the
 * customer confirms. Proves the "model prepares, human confirms" contract end to end.
 */
class AssistantBookingIT extends IntegrationTest {

    @Autowired
    ToolsFactory tools;

    @Autowired
    JwtTokenService jwt;

    @Test
    void toolHoldsSeatsAndATypedYesPaysAndConfirmsExactlyOnce() throws Exception {
        var show = fixtures.newShow();
        String token = fixtures.customerToken();
        AuthenticatedUser user = jwt.verify(token).orElseThrow();
        var findings = new ToolFindings();

        // What the LLM does when the customer says "book 2 seats for this show"
        var hold = (HoldResult) tools.forChat(user.id(), user.id() + ":conv-1", findings).holdSeats(show.showId(), 2, null);
        assertThat(hold.summary()).contains("B").contains("PRIME");   // best seats: the PRIME row, side by side
        assertThat(findings.actions()).hasSize(1);
        long bookingId = findings.actions().getFirst().bookingId();
        getAs(token, "/api/v1/bookings/" + bookingId).andExpect(jsonPath("$.status").value("PENDING_PAYMENT"));

        // The customer types "yes" -> deterministic confirmation, no LLM involved (AI is off in tests)
        postAs(token, "/api/v1/assistant/chat", "{\"conversationId\":\"conv-1\",\"message\":\"Yes!\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("action"))
                .andExpect(jsonPath("$.answer").value(org.hamcrest.Matchers.containsString("Booked!")));
        getAs(token, "/api/v1/bookings/" + bookingId).andExpect(jsonPath("$.status").value("CONFIRMED"));

        // A second click on the old card does not pay again
        postAs(token, "/api/v1/assistant/actions/" + hold.actionId() + "/confirm", null)
                .andExpect(jsonPath("$.message").value("This request is already being handled."));
        java.util.List<String> paid = read(getAs(token, "/api/v1/payments?bookingId=" + bookingId),
                "$[?(@.status == 'SUCCEEDED')].id");
        assertThat(paid).hasSize(1);
    }

    @Test
    void rejectingReleasesTheSeatsAndOthersCannotTouchMyAction() throws Exception {
        var show = fixtures.newShow();
        String token = fixtures.customerToken();
        AuthenticatedUser user = jwt.verify(token).orElseThrow();

        var hold = (HoldResult) tools.forChat(user.id(), user.id() + ":conv-2", new ToolFindings())
                .holdSeats(show.showId(), 3, "PRIME");

        postAs(fixtures.customerToken(), "/api/v1/assistant/actions/" + hold.actionId() + "/confirm", null)
                .andExpect(status().isNotFound());

        postAs(token, "/api/v1/assistant/actions/" + hold.actionId() + "/reject", null)
                .andExpect(jsonPath("$.status").value("REJECTED"));
        java.util.List<String> free = read(getAs(null, "/api/v1/shows/" + show.showId() + "/seat-map"),
                "$.rows[*].seats[?(@.status == 'AVAILABLE')].label");
        assertThat(free).hasSize(10);
    }
}
