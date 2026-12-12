package com.hungrycoders.bookkaro.assistant.rag;

import java.time.Clock;
import java.util.List;
import java.util.UUID;
import com.hungrycoders.bookkaro.assistant.entity.PolicyChunkVector;
import com.hungrycoders.bookkaro.assistant.entity.PolicyDocumentEntity;
import com.hungrycoders.bookkaro.assistant.repository.PolicyChunkVectorRepository;
import com.hungrycoders.bookkaro.assistant.repository.PolicyDocumentRepository;
import com.hungrycoders.bookkaro.common.event.EventPublisher;
import com.hungrycoders.bookkaro.contracts.assistant.PolicyEmbeddingFinished;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class PolicyEmbeddingResultStore {
    private final PolicyDocumentRepository documents;
    private final PolicyChunkVectorRepository chunks;
    private final EventPublisher events;
    private final Clock clock;

    PolicyEmbeddingResultStore(PolicyDocumentRepository documents, PolicyChunkVectorRepository chunks,
                               EventPublisher events, Clock clock) {
        this.documents = documents;
        this.chunks = chunks;
        this.events = events;
        this.clock = clock;
    }

    // Save vectors, document status and the uploader's outbox event in one transaction.
    @Transactional
    public void finish(PolicyDocumentEntity snapshot, List<PolicyChunkVector> rows, String model, String error) {
        documents.lockDocument(snapshot.name()).ifPresent(current -> {
            // An admin may have replaced the document while the embedding request was in flight.
            if (!current.embeddingRevision().equals(snapshot.embeddingRevision())
                    || current.embeddingStatus() != PolicyDocumentEntity.EmbeddingStatus.PENDING) return;
            var now = clock.instant();
            if (error == null) {
                chunks.deleteByDocument(current.name());
                chunks.saveAll(rows);
                current.markEmbedded(model, now);
            } else {
                current.markFailed(error);
            }
            if (current.uploadedBy() != null) {
                events.publish(new PolicyEmbeddingFinished(UUID.randomUUID(), now, current.name(),
                        current.uploadedBy(), error == null));
            }
        });
    }
}
