package com.hungrycoders.bookkaro.assistant.rag;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

import com.hungrycoders.bookkaro.assistant.entity.PolicyChunkVector;
import com.hungrycoders.bookkaro.assistant.repository.PolicyChunkVectorRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Vector search over the policy documents (pgvector).
 *
 * <pre>
 * index:   each "## " section ──embedding model──► vector ──► one row in assistant.policy_chunk
 * search:  question ──embedding model──► vector ──► the nearest rows (SQL: ORDER BY embedding &lt;=&gt; question)
 * </pre>
 *
 * When it indexes:
 * <ul>
 *   <li>at start-up: every document whose text (or the embedding model) changed since last time</li>
 *   <li>after an admin uploads or deletes a document ({@link PolicyDocumentChanged})</li>
 * </ul>
 *
 * It is only used when an embedding model is configured ({@code spring.ai.model.embedding}) and indexing
 * worked. Otherwise {@link PolicyKnowledgeBase} uses keyword search, so the chat keeps working.
 */
@Component
public class PolicyVectorIndex {

    private static final Logger log = LoggerFactory.getLogger(PolicyVectorIndex.class);

    private final EmbeddingModel embeddings;   // null when no embedding model is configured
    private final PolicyChunkVectorRepository rows;
    private final PolicyDocumentService documents;
    private final TransactionTemplate newTransaction;
    private final String model;
    private final Clock clock;
    private volatile boolean ready;

    PolicyVectorIndex(ObjectProvider<EmbeddingModel> embeddingModel, PolicyChunkVectorRepository rows,
                      PolicyDocumentService documents, PlatformTransactionManager transactions,
                      @Value("${bookkaro.ai.embedding-model}") String model, Clock clock) {
        this.embeddings = embeddingModel.getIfAvailable();
        this.rows = rows;
        this.documents = documents;
        this.newTransaction = new TransactionTemplate(transactions);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.model = model;
        this.clock = clock;
    }

    /** True when vector search can be used. */
    public boolean isReady() {
        return ready;
    }

    public String modelName() {
        return model;
    }

    // --- indexing

    @EventListener(ApplicationReadyEvent.class)
    public void indexAllDocuments() {
        if (embeddings == null) {
            log.info("No embedding model configured: policy search uses keywords");
            return;
        }
        try {
            List<PolicyDocument> all = documents.all();
            int changed = 0;
            for (PolicyDocument document : all) {
                if (indexIfChanged(document)) changed++;
            }
            List<String> names = all.stream().map(PolicyDocument::name).toList();
            newTransaction.executeWithoutResult(status -> rows.deleteByDocumentNotIn(names));
            ready = true;
            log.info("Policy vector index ready: {} documents, {} re-embedded with {}", all.size(), changed, model);
        } catch (RuntimeException e) {
            ready = false;
            log.warn("Policy vector index not ready, using keyword search: {}", e.toString());
        }
    }

    /** Runs after the upload or delete is committed, so the document is really saved. */
    @TransactionalEventListener
    void onDocumentChanged(PolicyDocumentChanged event) {
        if (embeddings == null) return;
        try {
            documents.find(event.name()).ifPresentOrElse(
                    this::indexIfChanged,
                    () -> newTransaction.executeWithoutResult(status -> rows.deleteByDocument(event.name())));
        } catch (RuntimeException e) {
            ready = false;   // the index is now out of date: use keyword search until the next restart
            log.warn("Could not index policy document '{}', using keyword search: {}", event.name(), e.toString());
        }
    }

    /** Embeds the document's sections and replaces its rows. Returns false when nothing changed. */
    private boolean indexIfChanged(PolicyDocument document) {
        String hash = sha256(model + "\n" + document.content());
        if (rows.existsByDocumentAndContentHash(document.name(), hash)) return false;

        // 1. Ask the embedding model for one vector per section (a remote call: outside any DB transaction)
        List<PolicyChunk> chunks = document.chunks();
        List<float[]> vectors = embeddings.embed(chunks.stream().map(PolicyChunk::indexText).toList());

        // 2. Replace this document's rows in one transaction
        Instant now = clock.instant();
        List<PolicyChunkVector> newRows = new ArrayList<>();
        for (int i = 0; i < chunks.size(); i++) {
            PolicyChunk chunk = chunks.get(i);
            newRows.add(new PolicyChunkVector(chunk.id(), document.name(), chunk.title(), chunk.section(),
                    chunk.content(), hash, model, toVectorText(vectors.get(i)), now));
        }
        newTransaction.executeWithoutResult(status -> {
            rows.deleteByDocument(document.name());
            rows.flush();   // delete before insert: the ids are the same
            rows.saveAll(newRows);
        });
        return true;
    }

    // --- searching

    /** The sections closest in meaning to the question, best first. Throws if the embedding model fails. */
    List<RetrievedChunk> search(String question, int topK) {
        String questionVector = toVectorText(embeddings.embed(question));
        return rows.findNearest(questionVector, model, topK).stream()
                .map(row -> new RetrievedChunk(
                        new PolicyChunk(row.getId(), row.getDocument(), row.getTitle(), row.getSection(), row.getContent()),
                        row.getScore()))
                .toList();
    }

    // --- helpers

    /** pgvector's text format: "[0.1,0.2,0.3]". */
    static String toVectorText(float[] vector) {
        StringBuilder text = new StringBuilder("[");
        for (int i = 0; i < vector.length; i++) {
            if (i > 0) text.append(',');
            text.append(vector[i]);
        }
        return text.append(']').toString();
    }

    private static String sha256(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
