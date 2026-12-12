package com.hungrycoders.bookkaro.it;

import com.hungrycoders.bookkaro.assistant.tools.BookKaroTools.HoldResult;
import com.hungrycoders.bookkaro.assistant.tools.ToolFindings;
import com.hungrycoders.bookkaro.assistant.tools.ToolsFactory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Booking through the assistant, without an LLM: we call the tool the way the model would, then the
 * customer confirms. Proves the "model prepares, human confirms" contract.
 */
class AssistantBookingIT extends IntegrationTest {

    @Autowired
    ToolsFactory tools;

    @Autowired
    FakeServices services;

    @Test
    void toolHoldsSeatsAndATypedYesPaysExactlyOnce() throws Exception {
        var show = services.newShow();
        String token = customerToken();
        long userId = userIdOf(token);
        var findings = new ToolFindings();

        // What the LLM does when the customer says "book 2 seats for this show"
        var hold = (HoldResult) tools.forChat(userId, userId + ":conv-1", findings).holdSeats(show.showId(), 2, null);
        assertThat(hold.summary()).contains("B1").contains("PRIME");
        assertThat(findings.actions()).hasSize(1);
        long bookingId = findings.actions().getFirst().bookingId();
        assertThat(services.booking(bookingId).status()).isEqualTo("PENDING_PAYMENT");

        // The customer types "yes" -> deterministic confirmation, no LLM involved (AI is off in tests)
        postAs(token, "/api/v1/assistant/chat", "{\"conversationId\":\"conv-1\",\"message\":\"Yes!\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("action"))
                .andExpect(jsonPath("$.answer").value(org.hamcrest.Matchers.containsString("Booked!")));
        assertThat(services.booking(bookingId).status()).isEqualTo("CONFIRMED");

        // A second click on the old card does not pay again
        postAs(token, "/api/v1/assistant/actions/" + hold.actionId() + "/confirm", null)
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Booked!")));
        assertThat(services.payments).containsOnlyOnce(bookingId);
    }

    @Test
    void confirmingAgainRecoversWhenPaymentSucceededButTheAssistantLostTheResult() throws Exception {
        var show = services.newShow();
        String token = customerToken();
        long userId = userIdOf(token);
        var findings = new ToolFindings();
        var hold = (HoldResult) tools.forChat(userId, userId + ":recovery", findings)
                .holdSeats(show.showId(), 2, null);
        var actionId = java.util.UUID.fromString(hold.actionId());
        long bookingId = findings.actions().getFirst().bookingId();
        db.sql("update assistant.pending_action set status = 'RUNNING' where id = ?").param(actionId).update();
        services.payWithSandboxCard(userId, bookingId);

        postAs(token, "/api/v1/assistant/actions/" + actionId + "/confirm", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DONE"))
                .andExpect(jsonPath("$.bookingStatus").value("CONFIRMED"));
        assertThat(services.payments).containsOnlyOnce(bookingId);
    }

    @Test
    void rejectingReleasesTheSeatsAndOthersCannotTouchMyAction() throws Exception {
        var show = services.newShow();
        String token = customerToken();
        long userId = userIdOf(token);

        var findings = new ToolFindings();
        var hold = (HoldResult) tools.forChat(userId, userId + ":conv-2", findings).holdSeats(show.showId(), 3, "PRIME");
        long bookingId = findings.actions().getFirst().bookingId();

        postAs(customerToken(), "/api/v1/assistant/actions/" + hold.actionId() + "/confirm", null)
                .andExpect(status().isNotFound());

        postAs(token, "/api/v1/assistant/actions/" + hold.actionId() + "/reject", null)
                .andExpect(jsonPath("$.status").value("REJECTED"));
        assertThat(services.booking(bookingId).status()).isEqualTo("CANCELLED");
    }
}
