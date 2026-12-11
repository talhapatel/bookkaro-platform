package com.hungrycoders.bookkaro.assistant.entity;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.ColumnTransformer;

/**
 * One policy section and its vector (table assistant.policy_chunk), used for vector search.
 *
 * <p>Postgres stores {@code embedding} as a pgvector {@code vector}. In Java it is the text form
 * {@code "[0.12,-0.30,...]"}; {@link ColumnTransformer} casts it to {@code vector} when saving.
 */
@Entity
@Table(name = "policy_chunk", schema = "assistant")
public class PolicyChunkVector {

    @Id
    private String id;

    private String document;
    private String title;
    private String section;

    @Column(columnDefinition = "text")
    private String content;

    private String contentHash;
    private String model;

    @Column(columnDefinition = "vector")
    @ColumnTransformer(write = "cast(? as vector)")
    private String embedding;

    private Instant createdAt;

    protected PolicyChunkVector() {
        // for JPA
    }

    public PolicyChunkVector(String id, String document, String title, String section, String content,
                             String contentHash, String model, String embedding, Instant createdAt) {
        this.id = id;
        this.document = document;
        this.title = title;
        this.section = section;
        this.content = content;
        this.contentHash = contentHash;
        this.model = model;
        this.embedding = embedding;
        this.createdAt = createdAt;
    }

    public String id() { return id; }
    public String document() { return document; }
    public String section() { return section; }
    public String model() { return model; }
}
