package com.hungrycoders.bookkaro.it;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * A tiny, offline stand-in for a real embedding model: each word adds 1 to one of 1024 slots.
 * Texts that share words get similar vectors, which is enough to test storing and searching with pgvector.
 * A text containing {@value #FAIL_WORD} makes it throw, like a real API that is down.
 */
@TestConfiguration(proxyBeanMethods = false)
class FakeEmbeddings {

    static final String FAIL_WORD = "EMBEDFAIL";

    @Bean
    EmbeddingModel fakeEmbeddingModel() {
        return new EmbeddingModel() {
            @Override
            public EmbeddingResponse call(EmbeddingRequest request) {
                List<Embedding> results = new ArrayList<>();
                for (String text : request.getInstructions()) {
                    results.add(new Embedding(vectorOf(text), results.size()));
                }
                return new EmbeddingResponse(results);
            }

            @Override
            public float[] embed(Document document) {
                return vectorOf(document.getText());
            }
        };
    }

    static float[] vectorOf(String text) {
        if (text.contains(FAIL_WORD)) throw new IllegalStateException("Embedding API is down (fake)");
        float[] vector = new float[1024];
        for (String word : text.toLowerCase(Locale.ROOT).split("[^a-z0-9]+")) {
            if (word.length() > 2) vector[Math.floorMod(word.hashCode(), 1024)] += 1;
        }
        vector[1023] += 0.01f;   // never all zeros
        return vector;
    }
}
