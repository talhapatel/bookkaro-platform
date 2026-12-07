package com.hungrycoders.bookkaro.it;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Admin console features: RAG documents, movie posters, AI model list. */
class AdminFeaturesIT extends IntegrationTest {

    private static final String DOC = """
            # Food and Beverages

            ## Popcorn combos
            The large popcorn combo costs Rs 450 and includes two soft drinks.
            """;

    @Test
    void uploadedDocumentIsChunkedIndexedAndUsedByTheAssistant() throws Exception {
        String admin = fixtures.adminToken();
        String name = "food-" + System.nanoTime() % 100000;

        putAs(admin, "/api/v1/admin/ai/documents/" + name, "{\"content\":" + quote(DOC) + "}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("UPLOADED"))
                .andExpect(jsonPath("$.chunks").value(1));

        getAs(admin, "/api/v1/admin/ai/documents/" + name).andExpect(jsonPath("$.chunks[0].section").value("Popcorn combos"));
        // RAG works even without an LLM: basic mode answers with the best matching section
        String reply = postAs(fixtures.customerToken(), "/api/v1/assistant/chat", "{\"message\":\"price of popcorn combo\"}")
                .andReturn().getResponse().getContentAsString();
        assertThat(reply).contains("Rs 450");

        mvc.perform(delete("/api/v1/admin/ai/documents/" + name).header("Authorization", "Bearer " + admin))
                .andExpect(status().isNoContent());
        mvc.perform(delete("/api/v1/admin/ai/documents/tickets-and-entry").header("Authorization", "Bearer " + admin))
                .andExpect(status().isConflict()); // built-in documents are read-only
    }

    @Test
    void customersCannotManageDocuments() throws Exception {
        getAs(fixtures.customerToken(), "/api/v1/admin/ai/documents").andExpect(status().isForbidden());
    }

    @Test
    void adminSetsAPosterUrlOnAMovie() throws Exception {
        String admin = fixtures.adminToken();
        String body = """
                {"title":"Poster Test %d","synopsis":"s","durationMinutes":120,"certificate":"UA","releaseDate":"2024-01-01",
                 "languages":["Hindi"],"genres":["Drama"],"posterColor":"#123456",
                 "posterUrl":"https://image.tmdb.org/t/p/w500/abc.jpg"}""".formatted(System.nanoTime() % 100000);
        long id = readLong(postAs(admin, "/api/v1/admin/movies", body).andExpect(status().isCreated()), "$.id");

        getAs(null, "/api/v1/movies/" + id).andExpect(jsonPath("$.posterUrl").value("https://image.tmdb.org/t/p/w500/abc.jpg"));
        putAs(admin, "/api/v1/admin/movies/" + id, body.replace("https://image", "http://image"))
                .andExpect(status().isBadRequest()); // only https links
        getAs(admin, "/api/v1/admin/movies").andExpect(status().isOk());
    }

    @Test
    void modelListIsEmptyWhenAiIsOff() throws Exception {
        getAs(null, "/api/v1/assistant/models").andExpect(jsonPath("$.provider").value("none"))
                .andExpect(jsonPath("$.models.length()").value(0));
    }

    private org.springframework.test.web.servlet.ResultActions putAs(String token, String url, String json) throws Exception {
        return mvc.perform(put(url).contentType(MediaType.APPLICATION_JSON).content(json).header("Authorization", "Bearer " + token));
    }

    private static String quote(String text) {
        return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"";
    }
}
