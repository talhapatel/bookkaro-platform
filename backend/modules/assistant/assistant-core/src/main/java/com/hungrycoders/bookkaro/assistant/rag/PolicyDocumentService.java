package com.hungrycoders.bookkaro.assistant.rag;

import com.hungrycoders.bookkaro.assistant.rag.PolicyDocument.Source;
import com.hungrycoders.bookkaro.common.error.BookKaroException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * The RAG "document library": built-in policies (in the jar) + documents an admin uploads (in Postgres).
 *
 * <p>After an upload or delete the knowledge base is re-indexed, so the assistant can answer from the new
 * text within seconds. Other app instances notice the change with a cheap check every 30 seconds.
 */
@Service
public class PolicyDocumentService {

    private static final Logger log = LoggerFactory.getLogger(PolicyDocumentService.class);
    private static final Pattern NAME = Pattern.compile("^[a-z0-9][a-z0-9-]{2,59}$");
    private static final int MAX_CHARACTERS = 100_000;

    private final JdbcClient db;
    private final Map<String, String> builtIn;
    private final ObjectProvider<UpgradingKnowledgeBase> knowledgeBase; // provider: the KB itself needs this service
    private final Clock clock;
    private volatile String lastSeenVersion = "";

    PolicyDocumentService(JdbcClient db, PolicyDocumentLoader loader, ObjectProvider<UpgradingKnowledgeBase> knowledgeBase,
                          Clock clock) {
        this.db = db;
        this.builtIn = loader.loadBuiltInDocuments();
        this.knowledgeBase = knowledgeBase;
        this.clock = clock;
    }

    public List<PolicyDocument> all() {
        List<PolicyDocument> documents = new ArrayList<>();
        builtIn.forEach((name, markdown) -> documents.add(new PolicyDocument(name,
                PolicyDocumentLoader.titleOf(markdown, name), Source.BUILT_IN, markdown,
                PolicyDocumentLoader.chunk(name, markdown), null)));
        documents.addAll(db.sql("select name, title, content, updated_at from assistant.policy_document order by name")
                .query((rs, n) -> uploaded(rs.getString("name"), rs.getString("title"), rs.getString("content"),
                        rs.getTimestamp("updated_at").toInstant()))
                .list());
        return documents;
    }

    /** Every chunk of every document - what the knowledge base indexes. */
    public List<PolicyChunk> allChunks() {
        return all().stream().flatMap(d -> d.chunks().stream()).toList();
    }

    public Optional<PolicyDocument> find(String name) {
        return all().stream().filter(d -> d.name().equals(name)).findFirst();
    }

    /** Create or replace an uploaded document, then re-index. */
    public PolicyDocument save(String name, String title, String markdown) {
        String content = markdown == null ? "" : markdown.strip();
        if (name == null || !NAME.matcher(name).matches()) {
            throw BookKaroException.badRequest("Name must be 3-60 characters: lowercase letters, digits and '-'");
        }
        if (builtIn.containsKey(name)) throw BookKaroException.conflict("'" + name + "' is a built-in document and cannot be replaced");
        if (content.isEmpty() || content.length() > MAX_CHARACTERS) {
            throw BookKaroException.badRequest("Content must be 1-" + MAX_CHARACTERS + " characters of Markdown");
        }
        String finalTitle = title == null || title.isBlank() ? PolicyDocumentLoader.titleOf(content, name) : title.strip();
        Timestamp now = Timestamp.from(clock.instant());
        db.sql("""
                        insert into assistant.policy_document (name, title, content, created_at, updated_at)
                        values (:name, :title, :content, :now, :now)
                        on conflict (name) do update set title = excluded.title, content = excluded.content,
                          updated_at = excluded.updated_at""")
                .param("name", name).param("title", finalTitle).param("content", content).param("now", now)
                .update();
        reindex("saved " + name);
        return find(name).orElseThrow();
    }

    public void delete(String name) {
        if (builtIn.containsKey(name)) throw BookKaroException.conflict("Built-in documents cannot be deleted");
        int deleted = db.sql("delete from assistant.policy_document where name = :name").param("name", name).update();
        if (deleted == 0) throw BookKaroException.notFound("Document", name);
        reindex("deleted " + name);
    }

    /** Another instance changed the documents? Then re-index here too. */
    @Scheduled(initialDelay = 30_000, fixedDelay = 30_000)
    void syncWithOtherInstances() {
        if (!version().equals(lastSeenVersion)) reindex("documents changed on another instance");
    }

    private void reindex(String reason) {
        lastSeenVersion = version();
        var kb = knowledgeBase.getIfAvailable();
        if (kb != null) {
            kb.reload();
            log.info("RAG re-indexed ({}): {} documents", reason, all().size());
        }
    }

    private String version() {
        return db.sql("select count(*) || ':' || coalesce(max(updated_at)::text, '-') from assistant.policy_document")
                .query(String.class).single();
    }

    private static PolicyDocument uploaded(String name, String title, String content, Instant updatedAt) {
        return new PolicyDocument(name, title, Source.UPLOADED, content, PolicyDocumentLoader.chunk(name, content), updatedAt);
    }
}
