package com.hungrycoders.bookkaro.assistant.rag;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

/**
 * Semantic search with embeddings stored in Postgres (pgvector extension).
 *
 * <pre>
 * INGEST (startup):  chunk text --embedding model--> float[768] --> INSERT ... embedding vector
 * QUERY:             question   --embedding model--> float[768] --> ORDER BY embedding &lt;=&gt; :q LIMIT k
 * </pre>
 * {@code <=>} is cosine DISTANCE (0 = identical), so similarity = 1 - distance.
 * Chunks are re-embedded only when their text or the embedding model changes (content hash).
 *
 * <p>Spring AI also ships a ready-made {@code PgVectorStore}; this hand-written version shows
 * what such a vector store does under the hood.
 */
public class PgVectorKnowledgeBase implements PolicyKnowledgeBase {

    private static final Logger log = LoggerFactory.getLogger(PgVectorKnowledgeBase.class);

    private final JdbcClient db;
    private final EmbeddingModel embeddings;
    private final String modelName;
    private final double minScore;

    public PgVectorKnowledgeBase(JdbcClient db, EmbeddingModel embeddings, String modelName, double minScore) {
        this.db = db;
        this.embeddings = embeddings;
        this.modelName = modelName;
        this.minScore = minScore;
    }

    /** Create table if needed and (re-)embed changed chunks. Idempotent: safe on every startup. */
    public void ingest(List<PolicyChunk> chunks) {
        db.sql("create extension if not exists vector").update();
        db.sql("create schema if not exists assistant").update();
        db.sql("""
                create table if not exists assistant.policy_chunk (
                    id text primary key, document text not null, title text not null, section text not null,
                    content text not null, content_hash text not null, model text not null, embedding vector not null)
                """).update();
        int embedded = 0;
        for (PolicyChunk chunk : chunks) {
            String hash = sha256(modelName + "|" + chunk.indexText());
            boolean upToDate = db.sql("select count(*) from assistant.policy_chunk where id = :id and content_hash = :h")
                    .param("id", chunk.id()).param("h", hash).query(Long.class).single() > 0;
            if (upToDate) continue;
            float[] vector = embeddings.embed(chunk.indexText());
            db.sql("""
                            insert into assistant.policy_chunk (id, document, title, section, content, content_hash, model, embedding)
                            values (:id, :doc, :title, :section, :content, :hash, :model, cast(:embedding as vector))
                            on conflict (id) do update set document = excluded.document, title = excluded.title,
                              section = excluded.section, content = excluded.content,
                              content_hash = excluded.content_hash, model = excluded.model, embedding = excluded.embedding""")
                    .param("id", chunk.id()).param("doc", chunk.document()).param("title", chunk.title())
                    .param("section", chunk.section()).param("content", chunk.content()).param("hash", hash)
                    .param("model", modelName).param("embedding", toPgVector(vector))
                    .update();
            embedded++;
        }
        db.sql("delete from assistant.policy_chunk where model <> :model").param("model", modelName).update();
        // chunks of deleted documents / removed sections
        if (!chunks.isEmpty()) {
            db.sql("delete from assistant.policy_chunk where id not in (:ids)")
                    .param("ids", chunks.stream().map(PolicyChunk::id).toList()).update();
        }
        log.info("Policy knowledge base ready: {} chunks ({} newly embedded with {})", chunks.size(), embedded, modelName);
    }

    @Override
    public List<RetrievedChunk> search(String question, int topK) {
        String query = toPgVector(embeddings.embed(question));
        return db.sql("""
                        select id, document, title, section, content, 1 - (embedding <=> cast(:q as vector)) as score
                        from assistant.policy_chunk
                        order by embedding <=> cast(:q as vector)
                        limit :k""")
                .param("q", query).param("k", topK)
                .query((rs, n) -> new RetrievedChunk(new PolicyChunk(rs.getString("id"), rs.getString("document"),
                        rs.getString("title"), rs.getString("section"), rs.getString("content")), rs.getDouble("score")))
                .list().stream()
                .filter(r -> r.score() >= minScore)
                .toList();
    }

    @Override
    public String strategyName() {
        return "pgvector";
    }

    static String toPgVector(float[] vector) {
        var sb = new StringBuilder("[");
        for (int i = 0; i < vector.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(vector[i]);
        }
        return sb.append(']').toString();
    }

    private static String sha256(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
