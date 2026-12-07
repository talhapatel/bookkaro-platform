package com.hungrycoders.bookkaro.it;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Admin console, AI part: RAG documents and the model list. */
class AiAdminIT extends IntegrationTest {

    private static final String DOC = """
            # Food and Beverages

            ## Popcorn combos
            The large popcorn combo costs Rs 450 and includes two soft drinks.
            """;

    @Test
    void uploadedDocumentIsChunkedIndexedAndUsedByTheAssistant() throws Exception {
        String admin = adminToken();
        String name = "food-" + System.nanoTime() % 100000;

        putAs(admin, "/api/v1/admin/ai/documents/" + name, "{\"content\":" + quote(DOC) + "}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("UPLOADED"))
                .andExpect(jsonPath("$.chunks").value(1));

        getAs(admin, "/api/v1/admin/ai/documents/" + name).andExpect(jsonPath("$.chunks[0].section").value("Popcorn combos"));
        // RAG works even without an LLM: basic mode answers with the best matching section
        String reply = postAs(customerToken(), "/api/v1/assistant/chat", "{\"message\":\"price of popcorn combo\"}")
                .andReturn().getResponse().getContentAsString();
        assertThat(reply).contains("Rs 450");

        mvc.perform(delete("/api/v1/admin/ai/documents/" + name).header("Authorization", "Bearer " + admin))
                .andExpect(status().isNoContent());
        mvc.perform(delete("/api/v1/admin/ai/documents/tickets-and-entry").header("Authorization", "Bearer " + admin))
                .andExpect(status().isConflict()); // built-in documents are read-only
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

    private static String quote(String text) {
        return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"";
    }
}
