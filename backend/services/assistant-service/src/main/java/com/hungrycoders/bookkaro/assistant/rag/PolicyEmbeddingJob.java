package com.hungrycoders.bookkaro.assistant.rag;

import com.hungrycoders.bookkaro.assistant.entity.PolicyChunkVector;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.hungrycoders.bookkaro.assistant.entity.PolicyDocumentEntity.EmbeddingStatus;
import com.hungrycoders.bookkaro.assistant.repository.PolicyDocumentRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Scheduled and manual embedding share a single worker in the assistant pod. */
@Component
public class PolicyEmbeddingJob {
    private static final Logger log = LoggerFactory.getLogger(PolicyEmbeddingJob.class);
    private final PolicyDocumentRepository documents;
    private final PolicyVectorIndex vectors;
    private final PolicyEmbeddingResultStore results;

    PolicyEmbeddingJob(PolicyDocumentRepository documents, PolicyVectorIndex vectors, PolicyEmbeddingResultStore results) {
        this.documents = documents;
        this.vectors = vectors;
        this.results = results;
    }

    @Scheduled(initialDelayString = "${bookkaro.ai.embedding-job.initial-delay-ms:10000}",
               fixedDelayString = "${bookkaro.ai.embedding-job.interval-ms:1200000}")
    public void embedWaitingDocuments() {
        if (!vectors.hasModel()) return;
        for (String name : documents.findNamesByStatus(List.of(EmbeddingStatus.PENDING, EmbeddingStatus.NO_MODEL))) {
            try {
                embed(name);
            } catch (RuntimeException failure) {
                log.error("Could not persist embedding result for {}", name, failure);
            }
        }
    }

    public synchronized void embed(String name) {
        if (!vectors.hasModel()) return;
        var document = documents.findById(name).orElse(null);
        if (document == null || document.embeddingStatus() != EmbeddingStatus.PENDING) return;
        List<PolicyChunkVector> rows;
        try {
            // Call the embedding provider before opening the transaction that updates the document and its vectors.
            rows = vectors.prepareVectors(name, PolicyDocumentLoader.chunk(name, document.content()));
        } catch (RuntimeException failure) {
            results.finish(document, List.of(), vectors.modelName(), readable(failure));
            return;
        }
        results.finish(document, rows, vectors.modelName(), null);
    }

    /** A short error for the admin page, with a hint for the most common mistake. */
    static String readable(RuntimeException e) {
        String message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        if (message.contains("404")) {
            message += " (404 = the embedding model or URL was not found: check EMBEDDING_MODEL and OPENAI_BASE_URL)";
        } else if (message.contains("401") || message.contains("403")) {
            message += " (check the API key: OPENAI_API_KEY)";
        } else if (message.contains("429")) {
            message += " (rate limit: try Embed now later)";
        }
        return message;
    }
}
