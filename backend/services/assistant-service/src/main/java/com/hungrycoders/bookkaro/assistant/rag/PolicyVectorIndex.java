package com.hungrycoders.bookkaro.assistant.rag;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import com.hungrycoders.bookkaro.assistant.entity.PolicyChunkVector;
import com.hungrycoders.bookkaro.assistant.repository.PolicyChunkVectorRepository;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingOptions;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The vector part of RAG (pgvector). Two jobs:
 * <pre>
 * store:   sections ──embedding model──► vectors ──► rows in assistant.policy_chunk
 * search:  question ──embedding model──► vector  ──► the nearest rows (SQL: ORDER BY embedding &lt;=&gt; question)
 * </pre>
 * WHEN to store is decided by {@link PolicyEmbeddingJob}.
 */
@Component
public class PolicyVectorIndex {

    private final EmbeddingModel embeddings;   // null when no embedding model is configured
    private final PolicyChunkVectorRepository rows;
    private final TransactionTemplate newTransaction;
    private final String model;
    private final Clock clock;

    PolicyVectorIndex(ObjectProvider<EmbeddingModel> embeddingModel, PolicyChunkVectorRepository rows,
                      PlatformTransactionManager transactions,
                      @Value("${bookkaro.ai.embedding-model}") String model, Clock clock) {
        this.embeddings = embeddingModel.getIfAvailable();
        this.rows = rows;
        this.newTransaction = new TransactionTemplate(transactions);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.model = model;
        this.clock = clock;
    }

    /** True when an embedding model is set up (AI_EMBEDDING_PROVIDER). */
    public boolean hasModel() {
        return embeddings != null;
    }

    public String modelName() {
        return model;
    }

    /** Embeds every section and replaces the document's rows. Throws if the embedding API fails. */
    public void replaceVectors(String document, List<PolicyChunk> chunks) {
        // 1. Ask the embedding model (a remote call: outside any database transaction)
        List<float[]> vectors = embed(chunks.stream().map(PolicyChunk::indexText).toList());

        // 2. Replace the rows in one transaction
        Instant now = clock.instant();
        List<PolicyChunkVector> newRows = new ArrayList<>();
        for (int i = 0; i < chunks.size(); i++) {
            PolicyChunk chunk = chunks.get(i);
            newRows.add(new PolicyChunkVector(chunk.id(), document, chunk.title(), chunk.section(), chunk.content(),
                    model, toVectorText(vectors.get(i)), now));
        }
        newTransaction.executeWithoutResult(status -> {
            rows.deleteByDocument(document);
            rows.flush();   // delete before insert: the ids are the same
            rows.saveAll(newRows);
        });
    }

    /** The sections closest in meaning to the question, best first. Throws if the embedding API fails. */
    List<RetrievedChunk> search(String question, int topK) {
        String questionVector = toVectorText(embed(List.of(question)).getFirst());
        return rows.findNearest(questionVector, model, topK).stream()
                .map(row -> new RetrievedChunk(
                        new PolicyChunk(row.getId(), row.getDocument(), row.getTitle(), row.getSection(), row.getContent()),
                        row.getScore()))
                .toList();
    }

    /**
     * One vector per text. The model name is sent with every request (like the chat does), so the provider
     * never gets a default model it doesn't know: Gemini answers 404 for OpenAI's default embedding model.
     */
    private List<float[]> embed(List<String> texts) {
        EmbeddingOptions options = EmbeddingOptions.builder().model(model).build();
        return embeddings.call(new EmbeddingRequest(texts, options)).getResults().stream()
                .map(Embedding::getOutput)
                .toList();
    }

    /** pgvector's text format: "[0.1,0.2,0.3]". */
    static String toVectorText(float[] vector) {
        StringBuilder text = new StringBuilder("[");
        for (int i = 0; i < vector.length; i++) {
            if (i > 0) text.append(',');
            text.append(vector[i]);
        }
        return text.append(']').toString();
    }
}
