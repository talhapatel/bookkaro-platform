package com.hungrycoders.bookkaro.assistant.rag;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * A mini "retrieval evaluation": for typical customer questions, the right policy section must be
 * in the top 3 results.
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

    @Test
    void fallsBackToKeywordsWhenVectorSearchReturnsNoMatches() {
        var documents = mock(PolicyDocumentService.class);
        var vectors = mock(PolicyVectorIndex.class);
        String question = "how much refund if I cancel my booking";
        when(documents.allEnabledEmbedded()).thenReturn(true);
        when(documents.enabledChunks()).thenReturn(new PolicyDocumentLoader().loadChunks());
        when(vectors.hasModel()).thenReturn(true);
        when(vectors.search(question, 3)).thenReturn(List.of());

        assertThat(new PolicyKnowledgeBase(documents, vectors).search(question, 3))
                .extracting(found -> found.chunk().section())
                .contains("How much refund do I get if I cancel");
    }

    @Test
    void keepsOnlySectionsCloseToTheBestMatch() {
        var found = List.of(chunk("refunds", 0.68), chunk("cinema cancels", 0.34), chunk("fees", 0.30));

        assertThat(PolicyKnowledgeBase.keepBest(found)).extracting(r -> r.chunk().section())
                .containsExactly("refunds", "cinema cancels");
        assertThat(PolicyKnowledgeBase.keepBest(List.of())).isEmpty();
    }

    private static RetrievedChunk chunk(String section, double score) {
        return new RetrievedChunk(new PolicyChunk(section, "doc", "Policy", section, "text"), score);
    }

    private void assertTop3(String question, String expectedSection) {
        assertThat(knowledgeBase.search(question, 3))
                .extracting(r -> r.chunk().section())
                .contains(expectedSection);
    }
}
