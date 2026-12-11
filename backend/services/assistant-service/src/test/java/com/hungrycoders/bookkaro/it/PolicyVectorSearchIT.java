package com.hungrycoders.bookkaro.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hungrycoders.bookkaro.assistant.rag.PolicyKnowledgeBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

/**
 * Vector RAG end to end, on a real Postgres with pgvector: documents are embedded and stored as vectors,
 * and search finds the nearest section. The original uploaded text stays in policy_document.
 */
@Import(FakeEmbeddings.class)
@TestPropertySource(properties = "bookkaro.ai.embedding-model=fake-words")
class PolicyVectorSearchIT extends IntegrationTest {

    @Autowired
    PolicyKnowledgeBase policies;

    @Test
    void builtInPoliciesAreStoredAsVectorsAtStartUp() {
        assertThat(policies.strategy()).isEqualTo("vector (fake-words)");
        assertThat(vectorRowsOf("cancellation-and-refunds")).isPositive();
    }

    @Test
    void uploadStoresTheOriginalTextAndVectorsAndSearchFindsIt() throws Exception {
        String admin = adminToken();
        String name = "food-" + System.nanoTime() % 100000;
        String markdown = """
                # Food and Beverages

                ## Popcorn combos
                The large popcorn combo costs Rs 450 and includes two soft drinks.
                """;

        putAs(admin, "/api/v1/admin/ai/documents/" + name, "{\"content\":" + quote(markdown) + "}")
                .andExpect(status().isOk());

        // the original text, for the admin page
        assertThat(db.sql("select content from assistant.policy_document where name = ?").param(name)
                .query(String.class).single()).isEqualTo(markdown.strip());
        // the vectors, for search
        assertThat(vectorRowsOf(name)).isEqualTo(1);
        assertThat(policies.search("popcorn combo price", 1))
                .extracting(found -> found.chunk().section()).containsExactly("Popcorn combos");

        mvc.perform(delete("/api/v1/admin/ai/documents/" + name).header("Authorization", "Bearer " + admin))
                .andExpect(status().isNoContent());
        assertThat(vectorRowsOf(name)).isZero();
    }

    private long vectorRowsOf(String document) {
        return db.sql("select count(*) from assistant.policy_chunk where document = ?").param(document)
                .query(Long.class).single();
    }

    private static String quote(String text) {
        return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"";
    }
}
