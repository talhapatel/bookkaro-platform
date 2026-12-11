package com.hungrycoders.bookkaro.assistant.rag;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.hungrycoders.bookkaro.assistant.entity.PolicyDocumentEntity;
import com.hungrycoders.bookkaro.assistant.entity.PolicyDocumentEntity.Source;
import com.hungrycoders.bookkaro.assistant.repository.PolicyChunkVectorRepository;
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
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * All policy documents, in one table (assistant.policy_document).
 * <ul>
 *   <li>Built-in: the .md files in the jar, copied into the table at start-up. Can be switched off, not deleted.</li>
 *   <li>Uploaded: added by an admin. Can be replaced, switched off and deleted.</li>
 * </ul>
 * After a change it publishes {@link PolicyDocumentChanged} through the outbox (same transaction as the change),
 * so it reaches Kafka even if the app crashes right after. {@link PolicyVectorIndex} then updates the vectors.
 */
@Service
public class PolicyDocumentService {

    private static final Logger log = LoggerFactory.getLogger(PolicyDocumentService.class);
    private static final Pattern NAME = Pattern.compile("^[a-z0-9][a-z0-9-]{2,59}$");
    private static final int MAX_CHARACTERS = 100_000;

    private final PolicyDocumentRepository documents;
    private final PolicyChunkVectorRepository vectors;
    private final PolicyDocumentLoader loader;
    private final EventPublisher events;   // outbox: saved in the same transaction, then sent to Kafka
    private final Clock clock;

    PolicyDocumentService(PolicyDocumentRepository documents, PolicyChunkVectorRepository vectors,
                          PolicyDocumentLoader loader, EventPublisher events, Clock clock) {
        this.documents = documents;
        this.vectors = vectors;
        this.loader = loader;
        this.events = events;
        this.clock = clock;
    }

    // --- start-up

    /** Copies the built-in .md files into the table. Runs before the vector index ({@code @Order(1)}). */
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
            log.info("Built-in policy '{}' copied into the database", name);
        });
        // a built-in file that was removed from the code
        documents.findAll().stream()
                .filter(d -> d.isBuiltIn() && !files.containsKey(d.name()))
                .forEach(documents::delete);
    }

    // --- reading

    public List<PolicyDocument> all() {
        Map<String, Long> vectorCounts = vectors.countPerDocument().stream()
                .collect(Collectors.toMap(PolicyChunkVectorRepository.VectorCount::getDocument,
                        PolicyChunkVectorRepository.VectorCount::getVectors));
        return documents.findAllByOrderByName().stream()
                .map(d -> PolicyDocument.from(d, vectorCounts.getOrDefault(d.name(), 0L)))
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

    // --- admin changes

    /** Creates or replaces an uploaded document. */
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
        document.update(finalTitle, content, now);
        documents.save(document);                                        // the original text, shown on the admin page
        events.publish(PolicyDocumentChanged.of(name, false, now));     // outbox -> Kafka -> PolicyVectorIndex embeds it
    }

    @Transactional
    public void delete(String name) {
        PolicyDocumentEntity document = documents.findById(name)
                .orElseThrow(() -> BookKaroException.notFound("Document", name));
        if (document.isBuiltIn()) throw BookKaroException.conflict("Built-in documents cannot be deleted");
        documents.delete(document);
        events.publish(PolicyDocumentChanged.of(name, false, clock.instant()));   // its vectors are removed
    }

    /** Switch a document on or off. Off = both searches skip it; its vectors are kept for when it comes back. */
    @Transactional
    public void setEnabled(String name, boolean enabled) {
        change(name, document -> document.setEnabled(enabled));
    }

    /** Asks the vector index to embed this document again (e.g. after a failure). */
    @Transactional
    public void reembed(String name) {
        change(name, PolicyDocumentEntity::markPending);
        events.publish(PolicyDocumentChanged.of(name, true, clock.instant()));
    }

    // --- embedding status, written by PolicyVectorIndex (each in its own small transaction)

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markEmbedded(String name) {
        documents.findById(name).ifPresent(d -> d.markEmbedded(clock.instant()));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markFailed(String name, String error) {
        documents.findById(name).ifPresent(d -> d.markFailed(error));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markNoModel(String name) {
        documents.findById(name).ifPresent(PolicyDocumentEntity::markNoModel);
    }

    /** True when every switched-on document has its vectors, so vector search sees everything. */
    public boolean allEnabledEmbedded() {
        return documents.countByEnabledTrueAndEmbeddingStatusNot(PolicyDocumentEntity.EmbeddingStatus.EMBEDDED) == 0;
    }

    private void change(String name, Consumer<PolicyDocumentEntity> change) {
        PolicyDocumentEntity document = documents.findById(name)
                .orElseThrow(() -> BookKaroException.notFound("Document", name));
        change.accept(document);
    }
}
