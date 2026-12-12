package com.hungrycoders.bookkaro.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import com.hungrycoders.bookkaro.assistant.rag.PolicyKnowledgeBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** Admin > AI & RAG without an embedding model: documents are stored, switched on/off, found by keyword search. */
class AiAdminIT extends IntegrationTest {

    @Test
    void demoAdminCanInspectRagStatusButCannotReadOrEditDocuments() throws Exception {
        String demo = token(com.hungrycoders.bookkaro.common.security.Role.DEMO_ADMIN);
        getAs(demo, "/api/v1/admin/ai/rag").andExpect(status().isOk());
        getAs(demo, "/api/v1/admin/ai/documents").andExpect(status().isForbidden());
        putAs(demo, "/api/v1/admin/ai/documents/demo-policy", "{\"content\":\"Example\"}")
                .andExpect(status().isForbidden());
    }

    static final String DOC = """
            # Food and Beverages

            ## Popcorn combos
            The large popcorn combo costs Rs 450 and includes two soft drinks.
            """;

    @Autowired
    PolicyKnowledgeBase policies;

    @Test
    void builtInPoliciesAreCopiedIntoTheTableAtStartUp() throws Exception {
        getAs(adminToken(), "/api/v1/admin/ai/documents")
                .andExpect(jsonPath("$[?(@.name == 'cancellation-and-refunds')].source").value("BUILT_IN"))
                .andExpect(jsonPath("$[?(@.name == 'cancellation-and-refunds')].enabled").value(true));
        getAs(adminToken(), "/api/v1/admin/ai/rag").andExpect(jsonPath("$.searchMode").value("keyword-tfidf (no embedding model set up)"));
    }

    @Test
    void uploadedDocumentIsStoredAndTheMissingModelIsExplained() throws Exception {
        String admin = adminToken();
        String name = "food-" + System.nanoTime() % 100000;

        putAs(admin, "/api/v1/admin/ai/documents/" + name, "{\"content\":" + quote(DOC) + "}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("UPLOADED"))
                .andExpect(jsonPath("$.sections").value(1));

        mvc.perform(post("/api/v1/admin/ai/documents/" + name + "/embed").header("Authorization", "Bearer " + admin))
                .andExpect(status().isConflict());

        // An older assistant pod may write this value after Flyway has already migrated the table.
        db.sql("update assistant.policy_document set embedding_status = 'NO_MODEL' where name = :name")
                .param("name", name).update();

        // without an embedding model the document waits, and the page says why
        getAs(admin, "/api/v1/admin/ai/documents/" + name)
                .andExpect(jsonPath("$.embeddingStatus").value("PENDING"))
                .andExpect(jsonPath("$.vectors").value(0))
                .andExpect(jsonPath("$.statusMessage").value(containsString("no embedding model is set up")));
        getAs(admin, "/api/v1/admin/ai/documents/" + name).andExpect(jsonPath("$.chunks[0].section").value("Popcorn combos"));

        mvc.perform(delete("/api/v1/admin/ai/documents/" + name).header("Authorization", "Bearer " + admin))
                .andExpect(status().isNoContent());
        mvc.perform(delete("/api/v1/admin/ai/documents/tickets-and-entry").header("Authorization", "Bearer " + admin))
                .andExpect(status().isConflict()); // built-in documents cannot be deleted
    }

    @Test
    void aSwitchedOffDocumentIsNotSearched() throws Exception {
        String admin = adminToken();
        String name = "snacks-" + System.nanoTime() % 100000;
        putAs(admin, "/api/v1/admin/ai/documents/" + name, "{\"content\":" + quote(DOC) + "}").andExpect(status().isOk());
        assertThat(sectionsFoundFor("popcorn combo price")).contains("Popcorn combos");

        setEnabled(admin, name, false).andExpect(jsonPath("$.enabled").value(false));
        assertThat(sectionsFoundFor("popcorn combo price")).doesNotContain("Popcorn combos");

        setEnabled(admin, name, true);
        assertThat(sectionsFoundFor("popcorn combo price")).contains("Popcorn combos");

        mvc.perform(delete("/api/v1/admin/ai/documents/" + name).header("Authorization", "Bearer " + admin));
    }

    @Test
    void customersCannotManageDocuments() throws Exception {
        getAs(customerToken(), "/api/v1/admin/ai/documents").andExpect(status().isForbidden());
    }

    @Test
    void modelListIsEmptyWhenAiIsOff() throws Exception {
        getAs(null, "/api/v1/assistant/models").andExpect(jsonPath("$.provider").value("none"))
                .andExpect(jsonPath("$.models.length()").value(0));
    }

    private List<String> sectionsFoundFor(String question) {
        return policies.search(question, 3).stream().map(found -> found.chunk().section()).toList();
    }

    private ResultActions setEnabled(String admin, String name, boolean on)
            throws Exception {
        return mvc.perform(patch("/api/v1/admin/ai/documents/" + name).header("Authorization", "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":" + on + "}"));
    }

    static String quote(String text) {
        return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"";
    }
}
