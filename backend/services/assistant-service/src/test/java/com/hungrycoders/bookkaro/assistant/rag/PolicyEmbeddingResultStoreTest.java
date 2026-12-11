package com.hungrycoders.bookkaro.assistant.rag;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import com.hungrycoders.bookkaro.assistant.entity.PolicyDocumentEntity;
import com.hungrycoders.bookkaro.assistant.repository.PolicyChunkVectorRepository;
import com.hungrycoders.bookkaro.assistant.repository.PolicyDocumentRepository;
import com.hungrycoders.bookkaro.common.event.EventPublisher;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class PolicyEmbeddingResultStoreTest {
    @Test
    void aReplacementDuringTheProviderCallKeepsItsOwnStatusAndVectors() {
        var documents = mock(PolicyDocumentRepository.class);
        var chunks = mock(PolicyChunkVectorRepository.class);
        var events = mock(EventPublisher.class);
        var store = new PolicyEmbeddingResultStore(documents, chunks, events, Clock.systemUTC());
        var snapshot = new PolicyDocumentEntity("refunds", PolicyDocumentEntity.Source.UPLOADED, Instant.EPOCH);
        var replacement = new PolicyDocumentEntity("refunds", PolicyDocumentEntity.Source.UPLOADED, Instant.EPOCH);
        replacement.setUploadedBy(42);
        when(documents.lockDocument("refunds")).thenReturn(Optional.of(replacement));

        store.finish(snapshot, List.of(), "model", null);
        store.finish(snapshot, List.of(), "model", "timeout");

        assertThat(replacement.embeddingStatus()).isEqualTo(PolicyDocumentEntity.EmbeddingStatus.PENDING);
        verifyNoInteractions(chunks, events);
    }
}
