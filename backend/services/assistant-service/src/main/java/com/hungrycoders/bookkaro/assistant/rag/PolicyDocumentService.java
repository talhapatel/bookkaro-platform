package com.hungrycoders.bookkaro.assistant.rag;

import com.hungrycoders.bookkaro.assistant.entity.UploadedDocument;
import com.hungrycoders.bookkaro.assistant.rag.PolicyDocument.Source;
import com.hungrycoders.bookkaro.assistant.repository.UploadedDocumentRepository;
import com.hungrycoders.bookkaro.common.error.BookKaroException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * The documents the assistant answers from: built-in policies (Markdown files in the jar)
 * plus documents an admin uploads (saved in Postgres).
 */
@Service
public class PolicyDocumentService {

    private static final Pattern NAME = Pattern.compile("^[a-z0-9][a-z0-9-]{2,59}$");
    private static final int MAX_CHARACTERS = 100_000;

    private final UploadedDocumentRepository uploads;
    private final Map<String, String> builtIn;   // name -> Markdown
    private final ApplicationEventPublisher events;
    private final Clock clock;

    PolicyDocumentService(UploadedDocumentRepository uploads, PolicyDocumentLoader loader,
                          ApplicationEventPublisher events, Clock clock) {
        this.uploads = uploads;
        this.builtIn = loader.loadBuiltInDocuments();
        this.events = events;
        this.clock = clock;
    }

    public List<PolicyDocument> all() {
        List<PolicyDocument> documents = new ArrayList<>();
        builtIn.forEach((name, markdown) -> documents.add(new PolicyDocument(name,
                PolicyDocumentLoader.titleOf(markdown, name), Source.BUILT_IN, markdown,
                PolicyDocumentLoader.chunk(name, markdown), null)));
        uploads.findAllByOrderByName().forEach(d -> documents.add(new PolicyDocument(d.name(), d.title(),
                Source.UPLOADED, d.content(), PolicyDocumentLoader.chunk(d.name(), d.content()), d.updatedAt())));
        return documents;
    }

    /** Every section of every document: what the search looks through. */
    public List<PolicyChunk> allChunks() {
        return all().stream().flatMap(d -> d.chunks().stream()).toList();
    }

    public Optional<PolicyDocument> find(String name) {
        return all().stream().filter(d -> d.name().equals(name)).findFirst();
    }

    /** Creates or replaces an uploaded document. */
    @Transactional
    public PolicyDocument save(String name, String title, String markdown) {
        String content = markdown == null ? "" : markdown.strip();
        if (name == null || !NAME.matcher(name).matches()) {
            throw BookKaroException.badRequest("Name must be 3-60 characters: lowercase letters, digits and '-'");
        }
        if (builtIn.containsKey(name)) {
            throw BookKaroException.conflict("'" + name + "' is a built-in document and cannot be replaced");
        }
        if (content.isEmpty() || content.length() > MAX_CHARACTERS) {
            throw BookKaroException.badRequest("Content must be 1-" + MAX_CHARACTERS + " characters of Markdown");
        }
        Instant now = clock.instant();
        UploadedDocument document = uploads.findById(name).orElseGet(() -> new UploadedDocument(name, now));
        String finalTitle = title == null || title.isBlank() ? PolicyDocumentLoader.titleOf(content, name) : title.strip();
        document.update(finalTitle, content, now);
        uploads.save(document);                            // the original text, shown on the admin page
        events.publishEvent(new PolicyDocumentChanged(name));   // after commit: PolicyVectorIndex embeds it
        return find(name).orElseThrow();
    }

    @Transactional
    public void delete(String name) {
        if (builtIn.containsKey(name)) throw BookKaroException.conflict("Built-in documents cannot be deleted");
        if (!uploads.existsById(name)) throw BookKaroException.notFound("Document", name);
        uploads.deleteById(name);
        events.publishEvent(new PolicyDocumentChanged(name));   // after commit: its vectors are removed
    }
}
