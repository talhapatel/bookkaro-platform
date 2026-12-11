package com.hungrycoders.bookkaro.assistant.rag;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

import com.hungrycoders.bookkaro.assistant.entity.PolicyDocumentEntity;
import com.hungrycoders.bookkaro.assistant.entity.PolicyDocumentEntity.Source;
import com.hungrycoders.bookkaro.assistant.repository.PolicyDocumentRepository;
import com.hungrycoders.bookkaro.common.error.BookKaroException;
import com.hungrycoders.bookkaro.common.event.EventPublisher;
import com.hungrycoders.bookkaro.contracts.assistant.PolicyDocumentChanged;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * All policy documents, in one table (assistant.policy_document).
 * <ul>
 *   <li>Built-in: the .md files in the jar, copied into the table at start-up. Can be switched off, not deleted.</li>
 *   <li>Uploaded: added by an admin. Can be replaced, switched off and deleted.</li>
 * </ul>
 * Every save stores the document as PENDING <b>and</b> a {@link PolicyDocumentChanged} event in the outbox, in
 * the same transaction. The event goes to Kafka and {@link PolicyEmbeddingJob} makes the vectors.
 */
@Service
public class PolicyDocumentService {

    private static final Logger log = LoggerFactory.getLogger(PolicyDocumentService.class);
    private static final Pattern NAME = Pattern.compile("^[a-z0-9][a-z0-9-]{2,59}$");
    private static final int MAX_CHARACTERS = 100_000;

    private final PolicyDocumentRepository documents;
    private final PolicyDocumentLoader loader;
    private final PolicyVectorIndex vectors;
    private final EventPublisher events;   // outbox: saved in the same transaction, then sent to Kafka
    private final Clock clock;

    PolicyDocumentService(PolicyDocumentRepository documents, PolicyDocumentLoader loader, PolicyVectorIndex vectors,
                          EventPublisher events, Clock clock) {
        this.documents = documents;
        this.loader = loader;
        this.vectors = vectors;
        this.events = events;
        this.clock = clock;
    }

    // --- start-up

    /** Copies the built-in .md files into the table; new or changed ones wait for embedding. */
    @EventListener(ApplicationReadyEvent.class)
    @Order(1)
    @Transactional
    public void copyBuiltInDocuments() {
        Instant now = clock.instant();
        Map<String, String> files = loader.loadBuiltInDocuments();
        files.forEach((name, markdown) -> {
            PolicyDocumentEntity document = documents.findById(name)
                    .orElseGet(() -> new PolicyDocumentEntity(name, Source.BUILT_IN, now));
            if (markdown.equals(document.content())) return;   // unchanged: keep its status and on/off switch
            document.update(PolicyDocumentLoader.titleOf(markdown, name), markdown, now);
            documents.save(document);
            events.publish(PolicyDocumentChanged.of(name, now));
            log.info("Built-in policy '{}' saved, waiting for embedding", name);
        });
        // a built-in file that was removed from the code (its vectors go with it: foreign key)
        documents.findAll().stream()
                .filter(d -> d.isBuiltIn() && !files.containsKey(d.name()))
                .forEach(documents::delete);
    }

    // --- reading

    /** Every document with its vector count (one query joining policy_document and policy_chunk). */
    public List<PolicyDocument> all() {
        Instant now = clock.instant();
        String model = vectors.hasModel() ? vectors.modelName() : null;
        return documents.findAllWithVectorCounts().stream()
                .map(row -> PolicyDocument.from(row.getDocument(), row.getVectors(), model, now))
                .toList();
    }

    public Optional<PolicyDocument> find(String name) {
        return all().stream().filter(d -> d.name().equals(name)).findFirst();
    }

    /** Sections of the switched-on documents: what keyword search looks through. */
    public List<PolicyChunk> enabledChunks() {
        return documents.findByEnabledTrueOrderByName().stream()
                .flatMap(d -> PolicyDocumentLoader.chunk(d.name(), d.content()).stream())
                .toList();
    }

    /** True when every switched-on document has its vectors, so vector search sees everything. */
    public boolean allEnabledEmbedded() {
        return documents.countByEnabledTrueAndEmbeddingStatusNot(PolicyDocumentEntity.EmbeddingStatus.EMBEDDED) == 0;
    }

    // --- admin changes

    /** Creates or replaces an uploaded document. It is embedded in the background. */
    @Transactional
    public void save(String name, String title, String markdown) {
        String content = markdown == null ? "" : markdown.strip();
        if (name == null || !NAME.matcher(name).matches()) {
            throw BookKaroException.badRequest("Name must be 3-60 characters: lowercase letters, digits and '-'");
        }
        if (content.isEmpty() || content.length() > MAX_CHARACTERS) {
            throw BookKaroException.badRequest("Content must be 1-" + MAX_CHARACTERS + " characters of Markdown");
        }
        Instant now = clock.instant();
        PolicyDocumentEntity document = documents.findById(name)
                .orElseGet(() -> new PolicyDocumentEntity(name, Source.UPLOADED, now));
        if (document.isBuiltIn()) {
            throw BookKaroException.conflict("'" + name + "' is a built-in document and cannot be replaced");
        }
        String finalTitle = title == null || title.isBlank() ? PolicyDocumentLoader.titleOf(content, name) : title.strip();
        document.update(finalTitle, content, now);              // the original text, status PENDING
        documents.save(document);
        events.publish(PolicyDocumentChanged.of(name, now));   // outbox -> Kafka -> PolicyEmbeddingJob
    }

    /** Deletes an uploaded document; its vectors are deleted with it (foreign key ON DELETE CASCADE). */
    @Transactional
    public void delete(String name) {
        PolicyDocumentEntity document = load(name);
        if (document.isBuiltIn()) throw BookKaroException.conflict("Built-in documents cannot be deleted");
        documents.delete(document);
    }

    /** Switch a document on or off. Off = both searches skip it; its vectors are kept for when it comes back. */
    @Transactional
    public void setEnabled(String name, boolean enabled) {
        load(name).setEnabled(enabled);
    }

    /** The "Re-embed" button: back to PENDING with a fresh retry count, and a new event. */
    @Transactional
    public void reembed(String name) {
        Instant now = clock.instant();
        load(name).waitForEmbedding(now);
        events.publish(PolicyDocumentChanged.of(name, now));
    }

    private PolicyDocumentEntity load(String name) {
        return documents.findById(name).orElseThrow(() -> BookKaroException.notFound("Document", name));
    }
}
