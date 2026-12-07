package com.hungrycoders.bookkaro.assistant.service;

import com.hungrycoders.bookkaro.assistant.rag.PolicyChunk;
import com.hungrycoders.bookkaro.assistant.rag.RetrievedChunk;
import org.junit.jupiter.api.Test;

import java.util.List;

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

    @Test
    void keepsOnlyChunksCloseToTheBestMatch() {
        var found = List.of(chunk("refunds", 0.68), chunk("cinema cancels", 0.34), chunk("fees", 0.30));

        assertThat(AssistantService.relevant(found)).extracting(r -> r.chunk().section())
                .containsExactly("refunds", "cinema cancels");
        assertThat(AssistantService.relevant(List.of())).isEmpty();
    }

    private static RetrievedChunk chunk(String section, double score) {
        return new RetrievedChunk(new PolicyChunk(section, "doc", "Policy", section, "text"), score);
    }
}
