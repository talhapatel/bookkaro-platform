package com.hungrycoders.bookkaro.assistant.rag;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.function.Consumer;

import com.hungrycoders.bookkaro.assistant.entity.PolicyDocumentEntity;
import com.hungrycoders.bookkaro.assistant.entity.PolicyDocumentEntity.EmbeddingStatus;
import com.hungrycoders.bookkaro.assistant.repository.PolicyDocumentRepository;
import com.hungrycoders.bookkaro.contracts.assistant.PolicyDocumentChanged;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.data.domain.Limit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Turns waiting policy documents into vectors. Works like the outbox relay:
 * <ul>
 *   <li><b>Fast path:</b> {@link PolicyDocumentChanged} arrives from Kafka: embed that document now.</li>
 *   <li><b>Safety net:</b> every 30 seconds, embed every document that is still PENDING, or FAILED and its wait
 *       is over. This catches a late or lost event, an embedding model switched on later, and API errors.</li>
 *   <li><b>Claim:</b> before embedding, a document is moved PENDING/FAILED -> EMBEDDING with one conditional
 *       UPDATE. Only one worker wins, so two pods (or the listener and the timer) never embed it twice.</li>
 * </ul>
 * The slow embedding call never runs inside a database transaction.
 */
@Component
public class PolicyEmbeddingJob {

    private static final Logger log = LoggerFactory.getLogger(PolicyEmbeddingJob.class);
    private static final List<EmbeddingStatus> WAITING = List.of(EmbeddingStatus.PENDING, EmbeddingStatus.FAILED);
    private static final Duration STUCK_AFTER = Duration.ofMinutes(10);   // a worker that crashed mid-way

    private final PolicyDocumentRepository documents;
    private final PolicyVectorIndex vectors;
    private final TransactionTemplate newTransaction;
    private final Clock clock;

    PolicyEmbeddingJob(PolicyDocumentRepository documents, PolicyVectorIndex vectors,
                       PlatformTransactionManager transactions, Clock clock) {
        this.documents = documents;
        this.vectors = vectors;
        this.newTransaction = new TransactionTemplate(transactions);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.clock = clock;
    }

    /** At start-up: documents embedded with a different model must be embedded again. */
    @EventListener(ApplicationReadyEvent.class)
    @Order(2)   // after PolicyDocumentService copied the built-in files
    public void requeueIfModelChanged() {
        if (!vectors.hasModel()) {
            log.info("No embedding model set up: policies wait as PENDING and are found by keyword search");
            return;
        }
        newTransaction.executeWithoutResult(status ->
                documents.findEmbeddedWithOtherModel(vectors.modelName(), EmbeddingStatus.EMBEDDED)
                        .forEach(document -> document.waitForEmbedding(clock.instant())));
    }

    /** Fast path. Runs after the delivering transaction commits, so the document is really saved. */
    @TransactionalEventListener(fallbackExecution = true)
    void onDocumentChanged(PolicyDocumentChanged event) {
        embed(event.documentName());
    }

    /** Safety net, every 30 seconds (bookkaro.ai.embedding-job.interval-ms). */
    @Scheduled(initialDelayString = "${bookkaro.ai.embedding-job.initial-delay-ms:10000}",
               fixedDelayString = "${bookkaro.ai.embedding-job.interval-ms:30000}")
    public void embedWaitingDocuments() {
        if (!vectors.hasModel()) return;
        Instant now = clock.instant();
        newTransaction.executeWithoutResult(status ->
                documents.releaseStuck(now.minus(STUCK_AFTER), EmbeddingStatus.EMBEDDING, EmbeddingStatus.PENDING));
        for (String name : documents.findDue(WAITING, now, PolicyDocumentEntity.MAX_ATTEMPTS, Limit.of(10))) {
            embed(name);
        }
    }

    /** Claims the document, embeds it and saves the result. Does nothing if another worker already has it. */
    public void embed(String name) {
        if (!vectors.hasModel()) return;

        // 1. Claim it (a short transaction)
        Integer claimed = newTransaction.execute(status -> documents.claim(name, clock.instant(), WAITING,
                EmbeddingStatus.EMBEDDING, PolicyDocumentEntity.MAX_ATTEMPTS));
        if (claimed == null || claimed == 0) return;
        PolicyDocumentEntity document = documents.findById(name).orElse(null);
        if (document == null) return;   // deleted in the meantime

        // 2. Embed (no transaction open) and 3. save the result
        try {
            vectors.replaceVectors(name, PolicyDocumentLoader.chunk(name, document.content()));
            update(name, d -> d.markEmbedded(vectors.modelName(), clock.instant()));
            log.info("Policy '{}' embedded with {}", name, vectors.modelName());
        } catch (RuntimeException e) {
            String error = readable(e);
            log.warn("Could not embed policy '{}': {}", name, error);
            update(name, d -> d.markFailed(error, clock.instant()));
        }
    }

    private void update(String name, Consumer<PolicyDocumentEntity> change) {
        newTransaction.executeWithoutResult(status -> documents.findById(name).ifPresent(change));
    }

    /** A short error for the admin page, with a hint for the most common mistake. */
    static String readable(RuntimeException e) {
        String message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        if (message.contains("404")) {
            message += " (404 = the embedding model or URL was not found: check EMBEDDING_MODEL and OPENAI_BASE_URL)";
        } else if (message.contains("401") || message.contains("403")) {
            message += " (check the API key: OPENAI_API_KEY)";
        } else if (message.contains("429")) {
            message += " (rate limit: it will try again later)";
        }
        return message;
    }
}
