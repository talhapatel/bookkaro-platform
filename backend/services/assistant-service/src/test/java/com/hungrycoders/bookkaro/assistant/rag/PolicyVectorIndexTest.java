package com.hungrycoders.bookkaro.assistant.rag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.util.List;

import com.hungrycoders.bookkaro.assistant.repository.PolicyChunkVectorRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.transaction.PlatformTransactionManager;

class PolicyVectorIndexTest {

    @Test
    @SuppressWarnings("unchecked")
    void sendsTheConfiguredModelNameWithEveryRequest() {
        // Without it the provider uses its own default model; Gemini answers 404 for OpenAI's default.
        EmbeddingModel embeddings = mock(EmbeddingModel.class);
        when(embeddings.call(any())).thenReturn(new EmbeddingResponse(List.of(new Embedding(new float[] {0.1f, 0.2f}, 0))));
        ObjectProvider<EmbeddingModel> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(embeddings);
        PolicyChunkVectorRepository rows = mock(PolicyChunkVectorRepository.class);
        when(rows.findNearest(anyString(), anyString(), anyInt())).thenReturn(List.of());
        var index = new PolicyVectorIndex(provider, rows, mock(PlatformTransactionManager.class),
                "gemini-embedding-001", Clock.systemUTC());

        index.search("refund if I cancel", 3);

        ArgumentCaptor<EmbeddingRequest> request = ArgumentCaptor.forClass(EmbeddingRequest.class);
        verify(embeddings).call(request.capture());
        assertThat(request.getValue().getOptions().getModel()).isEqualTo("gemini-embedding-001");
        verify(rows).findNearest("[0.1,0.2]", "gemini-embedding-001", 3);
    }

    @Test
    void errorsGetAHintForTheAdminPage() {
        assertThat(PolicyEmbeddingJob.readable(new IllegalStateException("HTTP 404 Not Found")))
                .contains("check EMBEDDING_MODEL and OPENAI_BASE_URL");
        assertThat(PolicyEmbeddingJob.readable(new IllegalStateException("401 Unauthorized"))).contains("OPENAI_API_KEY");
    }
}
