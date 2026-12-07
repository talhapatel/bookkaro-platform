package com.hungrycoders.bookkaro.assistant.rag;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A mini "retrieval evaluation": for typical customer questions, the right policy section must be
 * in the top 3 results. Run the same idea against the pgvector store to compare embedding models.
 */
class PolicyRetrievalTest {

    private final KeywordKnowledgeBase knowledgeBase = new KeywordKnowledgeBase(new PolicyDocumentLoader().loadChunks());

    @Test
    void chunksEveryPolicySection() {
        var chunks = new PolicyDocumentLoader().loadChunks();
        assertThat(chunks).hasSizeGreaterThan(15);
        assertThat(chunks).allSatisfy(c -> assertThat(c.content()).isNotBlank());
    }

    @Test
    void findsRefundRulesForCancellationQuestions() {
        assertTop3("how much refund if I cancel my booking", "How much refund do I get if I cancel");
    }

    @Test
    void findsHoldRulesForTimerQuestions() {
        assertTop3("how many minutes are my seats held", "How long are my seats held");
    }

    @Test
    void findsCouponHelp() {
        assertTop3("my coupon was not applied why", "Why was my coupon not applied");
    }

    private void assertTop3(String question, String expectedSection) {
        assertThat(knowledgeBase.search(question, 3))
                .extracting(r -> r.chunk().section())
                .contains(expectedSection);
    }
}
