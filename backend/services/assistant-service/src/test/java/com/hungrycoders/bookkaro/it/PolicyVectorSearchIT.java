package com.hungrycoders.bookkaro.it;

import static com.hungrycoders.bookkaro.it.AiAdminIT.DOC;
import static com.hungrycoders.bookkaro.it.AiAdminIT.quote;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.List;

import com.hungrycoders.bookkaro.assistant.rag.PolicyKnowledgeBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;

/**
 * Vector RAG end to end, on a real Postgres with pgvector:
 * save (PENDING + outbox event) -> event / embedding job -> vectors in policy_chunk -> search finds it.
 * The original text stays in policy_document. Uses a small fake embedding model (no internet).
 */
@Import(FakeEmbeddings.class)
@TestPropertySource(properties = {
        "bookkaro.ai.embedding-model=fake-words",
        "bookkaro.ai.embedding-job.initial-delay-ms=0",
        "bookkaro.ai.embedding-job.interval-ms=300"
})
class PolicyVectorSearchIT extends IntegrationTest {

    private static final Duration WAIT = Duration.ofSeconds(15);

    @Autowired
    PolicyKnowledgeBase policies;

    @Test
    void builtInPoliciesAreEmbeddedByTheJob() {
        await().atMost(WAIT).untilAsserted(() -> {
            assertThat(vectorRowsOf("cancellation-and-refunds")).isPositive();
            assertThat(statusOf("cancellation-and-refunds")).isEqualTo("EMBEDDED");
        });
    }

    @Test
    void uploadIsEmbeddedInTheBackgroundAndFoundBySearch() throws Exception {
        String admin = adminToken();
        String name = "food-" + System.nanoTime() % 100000;

        putAs(admin, "/api/v1/admin/ai/documents/" + name, "{\"content\":" + quote(DOC) + "}")
                .andExpect(status().isOk());

        await().atMost(WAIT).untilAsserted(() ->
                getAs(admin, "/api/v1/admin/ai/documents/" + name)
                        .andExpect(jsonPath("$.embeddingStatus").value("EMBEDDED"))
                        .andExpect(jsonPath("$.vectors").value(1))
                        .andExpect(jsonPath("$.statusMessage").value("Embedded: 1 of 1 sections have a vector (fake-words).")));
        // the original text, for the admin page
        assertThat(db.sql("select content from assistant.policy_document where name = ?").param(name)
                .query(String.class).single()).isEqualTo(DOC.strip());
        await().atMost(WAIT).until(() -> policies.strategy().startsWith("vector"));
        assertThat(sectionsFoundFor("popcorn combo price")).first().isEqualTo("Popcorn combos");

        // switched off: vector search skips it
        setEnabled(admin, name, false);
        assertThat(sectionsFoundFor("popcorn combo price")).doesNotContain("Popcorn combos");

        // deleted: its vectors go with it (foreign key)
        deleteDocument(admin, name);
        assertThat(vectorRowsOf(name)).isZero();
    }

    @Test
    void aFailedEmbeddingIsExplainedRetriedLaterAndSearchFallsBackToKeywords() throws Exception {
        String admin = adminToken();
        String name = "broken-" + System.nanoTime() % 100000;
        String markdown = "# Broken\n\n## Popcorn refills\nFree popcorn refills on Tuesdays. " + FakeEmbeddings.FAIL_WORD;

        putAs(admin, "/api/v1/admin/ai/documents/" + name, "{\"content\":" + quote(markdown) + "}")
                .andExpect(status().isOk());

        await().atMost(WAIT).untilAsserted(() ->
                getAs(admin, "/api/v1/admin/ai/documents/" + name)
                        .andExpect(jsonPath("$.embeddingStatus").value("FAILED"))
                        .andExpect(jsonPath("$.embeddingAttempts").value(1))
                        .andExpect(jsonPath("$.statusMessage").value(containsString("Embedding API is down (fake)")))
                        .andExpect(jsonPath("$.statusMessage").value(containsString("Next try in about"))));
        // not every switched-on document has vectors: keyword search is used, and it still finds it
        assertThat(policies.strategy()).startsWith("keyword-tfidf");
        assertThat(sectionsFoundFor("popcorn refills tuesday")).contains("Popcorn refills");

        // Re-embed: back to PENDING with a fresh count (it fails again, the fake API is still "down")
        mvc.perform(post("/api/v1/admin/ai/documents/" + name + "/embed").header("Authorization", "Bearer " + admin))
                .andExpect(status().isAccepted());
        await().atMost(WAIT).untilAsserted(() ->
                getAs(admin, "/api/v1/admin/ai/documents/" + name).andExpect(jsonPath("$.embeddingAttempts").value(1)));

        // switching it off makes vector search usable again
        setEnabled(admin, name, false);
        await().atMost(WAIT).until(() -> policies.strategy().startsWith("vector"));

        deleteDocument(admin, name);
    }

    private void setEnabled(String admin, String name, boolean on) throws Exception {
        mvc.perform(patch("/api/v1/admin/ai/documents/" + name).header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":" + on + "}"))
                .andExpect(status().isOk());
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

    private String statusOf(String document) {
        return db.sql("select embedding_status from assistant.policy_document where name = ?").param(document)
                .query(String.class).single();
    }
}
