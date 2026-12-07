package com.hungrycoders.bookkaro.assistant.rag;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * The ONE {@link PolicyKnowledgeBase} the app uses - a <b>Proxy</b> that hides two things from callers:
 * <ol>
 *   <li><b>Upgrade:</b> start with keyword search, switch to vector search (pgvector) as soon as the embedding
 *       model answers. In Docker the app often starts before Ollama has downloaded its models; instead of failing
 *       we degrade gracefully and retry in the background.</li>
 *   <li><b>Reload:</b> when an admin uploads or deletes a document, {@link #reload()} rebuilds the index.</li>
 * </ol>
 */
public class UpgradingKnowledgeBase implements PolicyKnowledgeBase {

    private static final Logger log = LoggerFactory.getLogger(UpgradingKnowledgeBase.class);

    private final Supplier<List<PolicyChunk>> documents;
    private final Supplier<PgVectorKnowledgeBase> vectorFactory; // null = keyword search only
    private volatile KeywordKnowledgeBase keyword;
    private volatile PgVectorKnowledgeBase vector;               // null until the embedding model is ready
    private final ScheduledExecutorService retries = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "rag-upgrade");
        t.setDaemon(true);
        return t;
    });

    public UpgradingKnowledgeBase(Supplier<List<PolicyChunk>> documents, Supplier<PgVectorKnowledgeBase> vectorFactory,
                                  long retrySeconds) {
        this.documents = documents;
        this.vectorFactory = vectorFactory;
        this.keyword = new KeywordKnowledgeBase(documents.get());
        if (vectorFactory == null) {
            retries.shutdown();
            return;
        }
        retries.scheduleWithFixedDelay(() -> {
            try {
                PgVectorKnowledgeBase ready = vectorFactory.get();
                ready.ingest(documents.get());
                vector = ready;
                log.info("RAG upgraded to {}", ready.strategyName());
                retries.shutdown();
            } catch (RuntimeException e) {
                log.info("Vector RAG not ready yet ({}); using keyword search and retrying in {}s",
                        e.getClass().getSimpleName(), retrySeconds);
            }
        }, 0, retrySeconds, TimeUnit.SECONDS);
    }

    /** Re-index all documents (after an upload / delete). */
    public synchronized void reload() {
        List<PolicyChunk> chunks = documents.get();
        keyword = new KeywordKnowledgeBase(chunks);
        if (vector != null) vector.ingest(chunks);
    }

    @Override
    public List<RetrievedChunk> search(String question, int topK) {
        return vector != null ? vector.search(question, topK) : keyword.search(question, topK);
    }

    @Override
    public String strategyName() {
        return vector != null ? vector.strategyName() : keyword.strategyName();
    }
}
