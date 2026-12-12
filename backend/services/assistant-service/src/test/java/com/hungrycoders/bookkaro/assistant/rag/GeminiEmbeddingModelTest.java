package com.hungrycoders.bookkaro.assistant.rag;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GeminiEmbeddingModelTest {
    @Test
    void acceptsVectorsWithoutUsageAndPreservesInputOrder() {
        var builder = RestClient.builder();
        var server = MockRestServiceServer.bindTo(builder).build();
        var model = new GeminiEmbeddingModel(builder, "https://example.test/v1beta/openai/", "test", "gemini-embedding-001");
        server.expect(requestTo("https://example.test/v1beta/openai/embeddings")).andRespond(withSuccess(
                """
                {"object":"list","data":[{"index":1,"embedding":[0.2]},{"index":0,"embedding":[0.1]}]}
                """, MediaType.APPLICATION_JSON));

        var results = model.call(new EmbeddingRequest(List.of("one", "two"), null)).getResults();
        assertThat(results.getFirst().getOutput()).containsExactly(0.1f);
        assertThat(results.getLast().getOutput()).containsExactly(0.2f);
        server.verify();
    }
}
