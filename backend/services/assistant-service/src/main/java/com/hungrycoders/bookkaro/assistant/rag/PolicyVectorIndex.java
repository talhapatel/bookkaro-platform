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
import com.hungrycoders.bookkaro.contracts.assistant.PolicyDocumentChanged;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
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
 *   <li>after an admin uploads, deletes or re-embeds a document: the {@link PolicyDocumentChanged} event
 *       comes through the outbox and Kafka, so the upload request returns at once and the embedding runs in
 *       the background (status PENDING until then)</li>
 * </ul>
 * Safe to receive an event twice: a document whose text did not change is not embedded again (content hash).
 * Each document's result (EMBEDDED / FAILED + error / NO_MODEL) is saved on the document, so the admin page
 * shows it. One failing document does not stop the others.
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

    /** True when an embedding model is configured. */
    public boolean hasModel() {
        return embeddings != null;
    }

    /** Vector search is used only when every switched-on document has its vectors; otherwise keyword search. */
    public boolean isReady() {
        return hasModel() && documents.allEnabledEmbedded();
    }

    public String modelName() {
        return model;
    }

    // --- indexing

    /** Runs after the built-in documents were copied into the table ({@code @Order(2)}). */
    @EventListener(ApplicationReadyEvent.class)
    @Order(2)
    public void indexAllDocuments() {
        List<PolicyDocument> all = documents.all();
        if (!hasModel()) {
            all.forEach(d -> documents.markNoModel(d.name()));
            log.info("No embedding model configured: policies are found by keyword search");
            return;
        }
        int embedded = 0;
        for (PolicyDocument document : all) {
            if (index(document, false)) embedded++;
        }
        List<String> names = all.stream().map(PolicyDocument::name).toList();
        newTransaction.executeWithoutResult(status -> rows.deleteByDocumentNotIn(names));
        log.info("Policy vectors: {} documents, {} embedded now with {}, vector search {}", all.size(), embedded,
                model, isReady() ? "ON" : "OFF (see the admin page)");
    }

    /**
     * Runs when the event arrives from Kafka (after the delivering transaction commits, so the slow embedding call
     * holds no database transaction open).
     */
    @TransactionalEventListener(fallbackExecution = true)
    void onDocumentChanged(PolicyDocumentChanged event) {
        documents.find(event.documentName()).ifPresentOrElse(
                document -> {
                    if (hasModel()) index(document, event.forceReembed());
                    else documents.markNoModel(document.name());
                },
                () -> newTransaction.executeWithoutResult(status -> rows.deleteByDocument(event.documentName())));
    }

    /**
     * Embeds the document's sections and replaces its rows, then saves the status on the document.
     * Returns true when it embedded, false when nothing changed or it failed.
     */
    private boolean index(PolicyDocument document, boolean force) {
        String hash = sha256(model + "\n" + document.content());
        if (!force && rows.existsByDocumentAndContentHash(document.name(), hash)) {
            documents.markEmbedded(document.name());   // already up to date
            return false;
        }
        try {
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
            documents.markEmbedded(document.name());
            return true;
        } catch (RuntimeException e) {
            log.warn("Could not embed policy '{}': {}", document.name(), e.toString());
            documents.markFailed(document.name(), e.getMessage() == null ? e.toString() : e.getMessage());
            return false;
        }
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
