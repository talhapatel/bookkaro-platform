package com.hungrycoders.bookkaro.it;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * The MCP server speaks JSON-RPC over HTTP. This is what Claude Desktop or MCP Inspector send.
 * (Stateless mode: no session handshake needed, every request stands alone.)
 */
class McpServerIT extends IntegrationTest {

    @Test
    void listsToolsWithSafetyHints() throws Exception {
        String tools = rpc(null, "tools/list", "{}");

        assertThat(tools).contains("find_showtimes", "hold_seats", "confirm_action", "search_policies")
                .contains("\"destructiveHint\":true");
    }

    @Test
    void servesPolicyResourcesAndPromptTemplates() throws Exception {
        assertThat(rpc(null, "resources/list", "{}")).contains("bookkaro://policies");
        assertThat(rpc(null, "resources/read", "{\"uri\":\"bookkaro://policies/cancellation-and-refunds\"}"))
                .contains("24 hours");
        assertThat(rpc(null, "prompts/get", "{\"name\":\"plan-movie-night\",\"arguments\":{\"city\":\"Pune\",\"people\":\"4\"}}"))
                .contains("Plan a movie night in Pune for 4 people");
    }

    @Test
    void knowsTheCallerFromTheBearerToken() throws Exception {
        String args = "{\"name\":\"my_bookings\",\"arguments\":{}}";

        assertThat(rpc(null, "tools/call", args)).contains("not signed in");
        assertThat(rpc(fixtures.customerToken(), "tools/call", args)).doesNotContain("not signed in");
    }

    private String rpc(String token, String method, String params) throws Exception {
        var request = post("/api/v1/mcp")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
                .content("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"%s\",\"params\":%s}".formatted(method, params));
        if (token != null) request.header("Authorization", "Bearer " + token);
        String body = mvc.perform(request).andReturn().getResponse().getContentAsString();
        assertThat(body).as("MCP response for " + method).doesNotContain("\"error\":{");
        return body;
    }
}
