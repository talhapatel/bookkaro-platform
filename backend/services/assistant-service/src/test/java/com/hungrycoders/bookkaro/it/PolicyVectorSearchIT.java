package com.hungrycoders.bookkaro.it;

import static com.hungrycoders.bookkaro.it.AiAdminIT.DOC;
import static com.hungrycoders.bookkaro.it.AiAdminIT.quote;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.List;

import com.hungrycoders.bookkaro.assistant.rag.PolicyKnowledgeBase;
import com.hungrycoders.bookkaro.assistant.rag.PolicyVectorIndex;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;

/**
 * Vector RAG end to end, on a real Postgres with pgvector:
 * upload -> outbox event -> vector index embeds it in the background -> stored as vectors -> search finds it.
 * The original uploaded text stays in policy_document.
 */
@Import(FakeEmbeddings.class)
@TestPropertySource(properties = "bookkaro.ai.embedding-model=fake-words")
class PolicyVectorSearchIT extends IntegrationTest {

    @Autowired
    PolicyKnowledgeBase policies;

    @Autowired
    PolicyVectorIndex index;

    @BeforeEach
    void indexWithThisTestsModel() {
        index.indexAllDocuments();   // other test classes share the database but use no embedding model
    }

    @Test
    void builtInPoliciesAreStoredAsVectors() throws Exception {
        assertThat(policies.strategy()).isEqualTo("vector (fake-words)");
        assertThat(vectorRowsOf("cancellation-and-refunds")).isPositive();
        getAs(adminToken(), "/api/v1/admin/ai/documents")
                .andExpect(jsonPath("$[?(@.name == 'cancellation-and-refunds')].embeddingStatus").value("EMBEDDED"));
    }

    @Test
    void uploadIsEmbeddedInTheBackgroundAndFoundBySearch() throws Exception {
        String admin = adminToken();
        String name = "food-" + System.nanoTime() % 100000;

        putAs(admin, "/api/v1/admin/ai/documents/" + name, "{\"content\":" + quote(DOC) + "}")
                .andExpect(status().isOk());

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                getAs(admin, "/api/v1/admin/ai/documents/" + name)
                        .andExpect(jsonPath("$.embeddingStatus").value("EMBEDDED"))
                        .andExpect(jsonPath("$.vectors").value(1)));
        // the original text, for the admin page
        assertThat(db.sql("select content from assistant.policy_document where name = ?").param(name)
                .query(String.class).single()).isEqualTo(DOC.strip());
        assertThat(sectionsFoundFor("popcorn combo price")).first().isEqualTo("Popcorn combos");

        // switched off: vector search skips it
        mvc.perform(patch("/api/v1/admin/ai/documents/" + name).header("Authorization", "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":false}"));
        assertThat(sectionsFoundFor("popcorn combo price")).doesNotContain("Popcorn combos");

        deleteDocument(admin, name);
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(vectorRowsOf(name)).isZero());
    }

    @Test
    void aFailedEmbeddingIsShownAndSearchFallsBackToKeywords() throws Exception {
        String admin = adminToken();
        String name = "broken-" + System.nanoTime() % 100000;
        String markdown = "# Broken\n\n## Popcorn refills\nFree popcorn refills on Tuesdays. " + FakeEmbeddings.FAIL_WORD;

        putAs(admin, "/api/v1/admin/ai/documents/" + name, "{\"content\":" + quote(markdown) + "}")
                .andExpect(status().isOk());

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                getAs(admin, "/api/v1/admin/ai/documents/" + name)
                        .andExpect(jsonPath("$.embeddingStatus").value("FAILED"))
                        .andExpect(jsonPath("$.embeddingError").value("Embedding API is down (fake)")));
        // not every switched-on document has vectors, so keyword search is used and still finds it
        assertThat(policies.strategy()).startsWith("keyword-tfidf");
        assertThat(sectionsFoundFor("popcorn refills tuesday")).contains("Popcorn refills");

        // switching it off makes vector search usable again
        mvc.perform(patch("/api/v1/admin/ai/documents/" + name).header("Authorization", "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":false}"));
        assertThat(policies.strategy()).isEqualTo("vector (fake-words)");

        deleteDocument(admin, name);
    }

    private void deleteDocument(String admin, String name) throws Exception {
        mvc.perform(delete("/api/v1/admin/ai/documents/" + name).header("Authorization", "Bearer " + admin))
                .andExpect(status().isNoContent());
    }

    private List<String> sectionsFoundFor(String question) {
        return policies.search(question, 3).stream().map(found -> found.chunk().section()).toList();
    }

    private long vectorRowsOf(String document) {
        return db.sql("select count(*) from assistant.policy_chunk where document = ?").param(document)
                .query(Long.class).single();
    }
}
