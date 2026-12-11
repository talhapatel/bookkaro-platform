package com.hungrycoders.bookkaro.assistant.rag;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * The {@link PolicyKnowledgeBase} used by the application. Starts with keyword search and switches to pgvector
 * once the embedding model responds (it may still be downloading at startup). {@link #reload()} rebuilds the
 * index after documents change.
 */
public class UpgradingKnowledgeBase implements PolicyKnowledgeBase {

    private static final Logger log = LoggerFactory.getLogger(UpgradingKnowledgeBase.class);

    private final Supplier<List<PolicyChunk>> documents;
    private final Supplier<PgVectorKnowledgeBase> vectorFactory; // null: keyword search only
    private volatile KeywordKnowledgeBase keyword;
    private volatile PgVectorKnowledgeBase vector;               // null until the embedding model is available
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

    /** Re-indexes all documents. */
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
