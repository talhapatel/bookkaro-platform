package com.hungrycoders.bookkaro.assistant.rag;

import java.net.URI;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Primary;
import org.springframework.core.type.AnnotatedTypeMetadata;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** Gemini's compatible endpoint may omit usage and the index of the first vector. */
@Component
@Primary
@Conditional(GeminiEmbeddingModel.Configured.class)
class GeminiEmbeddingModel implements EmbeddingModel {
    static final String ENDPOINT = "${spring.ai.openai.embedding.base-url:${spring.ai.openai.base-url}}";
    private final RestClient client;
    private final String defaultModel;

    GeminiEmbeddingModel(RestClient.Builder builder, @Value(ENDPOINT) String endpoint,
            @Value("${spring.ai.openai.embedding.api-key:${spring.ai.openai.api-key}}") String key,
            @Value("${bookkaro.ai.embedding-model}") String defaultModel) {
        this.client = builder.baseUrl(endpoint).defaultHeaders(headers -> headers.setBearerAuth(key)).build();
        this.defaultModel = defaultModel;
    }

    static class Configured implements Condition {
        public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
            var env = context.getEnvironment();
            if (!"openai".equals(env.getProperty("spring.ai.model.embedding"))) return false;
            String endpoint = env.resolvePlaceholders(ENDPOINT);
            return endpoint.startsWith("https://") &&
                    "generativelanguage.googleapis.com".equalsIgnoreCase(URI.create(endpoint).getHost());
        }
    }

    @Override
    public EmbeddingResponse call(EmbeddingRequest request) {
        String model = request.getOptions() == null ? null : request.getOptions().getModel();
        var input = request.getInstructions();
        Payload result = client.post().uri("/embeddings")
                .body(Map.of("model", model == null ? defaultModel : model, "input", input, "encoding_format", "float"))
                .retrieve().body(Payload.class);
        if (result == null || result.data() == null || result.data().size() != input.size()) {
            throw new IllegalStateException("Gemini returned an incomplete embedding batch");
        }
        Embedding[] ordered = new Embedding[input.size()];
        for (Row row : result.data()) {
            int index = row == null ? -1 : Objects.requireNonNullElse(row.index(), 0);
            if (index < 0 || index >= ordered.length || ordered[index] != null
                    || row.embedding() == null || row.embedding().length == 0) {
                throw new IllegalStateException("Gemini returned an invalid embedding row");
            }
            ordered[index] = new Embedding(row.embedding(), index);
        }
        return new EmbeddingResponse(Arrays.asList(ordered));
    }

    @Override
    public float[] embed(Document document) {
        return embed(document.getText());
    }

    record Payload(List<Row> data) {}
    record Row(Integer index, float[] embedding) {}
}
