package com.hungrycoders.bookkaro.assistant.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** The small deterministic rules around the LLM - cheap to test, and they matter most for safety. */
class AssistantRulesTest {

    @Test
    void onlyShortExactAnswersConfirmOrReject() {
        assertThat(ConfirmationIntent.of("Yes!")).isEqualTo(ConfirmationIntent.YES);
        assertThat(ConfirmationIntent.of("  go ahead ")).isEqualTo(ConfirmationIntent.YES);
        assertThat(ConfirmationIntent.of("no thanks")).isEqualTo(ConfirmationIntent.NO);
        // a new request, not an answer to the card:
        assertThat(ConfirmationIntent.of("yes but make it 3 seats")).isEqualTo(ConfirmationIntent.NONE);
        assertThat(ConfirmationIntent.of("cancel my booking for Sunday")).isEqualTo(ConfirmationIntent.NONE);
    }

}
