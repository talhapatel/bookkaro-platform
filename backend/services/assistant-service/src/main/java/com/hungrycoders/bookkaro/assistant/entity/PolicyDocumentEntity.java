package com.hungrycoders.bookkaro.assistant.entity;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * A policy document the assistant can use (table assistant.policy_document).
 * Holds the ORIGINAL Markdown (shown on the admin page), whether it is switched on, and whether its sections
 * have been turned into vectors (rows in assistant.policy_chunk).
 */
@Entity
@Table(name = "policy_document", schema = "assistant")
public class PolicyDocumentEntity {

    public enum Source { BUILT_IN, UPLOADED }

    /** Where the vectors are: PENDING = not done yet, NO_MODEL = no embedding model set up (keyword search only). */
    public enum EmbeddingStatus { PENDING, EMBEDDED, FAILED, NO_MODEL }

    @Id
    private String name;           // e.g. "food-and-beverages"
    private String title;

    @Column(columnDefinition = "text")
    private String content;

    @Enumerated(EnumType.STRING)
    private Source source;

    private boolean enabled;

    @Enumerated(EnumType.STRING)
    private EmbeddingStatus embeddingStatus;

    private String embeddingError;
    private Instant embeddedAt;
    private Instant createdAt;
    private Instant updatedAt;

    protected PolicyDocumentEntity() {
        // for JPA
    }

    public PolicyDocumentEntity(String name, Source source, Instant now) {
        this.name = name;
        this.source = source;
        this.enabled = true;
        this.embeddingStatus = EmbeddingStatus.PENDING;
        this.createdAt = now;
    }

    /** New text: the vectors must be made again. */
    public void update(String title, String content, Instant now) {
        this.title = title;
        this.content = content;
        this.updatedAt = now;
        this.embeddingStatus = EmbeddingStatus.PENDING;
        this.embeddingError = null;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    /** Waiting for the vector index (after an upload or the "Re-embed" button). */
    public void markPending() {
        this.embeddingStatus = EmbeddingStatus.PENDING;
        this.embeddingError = null;
    }

    public void markEmbedded(Instant now) {
        this.embeddingStatus = EmbeddingStatus.EMBEDDED;
        this.embeddingError = null;
        this.embeddedAt = now;
    }

    public void markFailed(String error) {
        this.embeddingStatus = EmbeddingStatus.FAILED;
        this.embeddingError = error == null ? "unknown error" : error.substring(0, Math.min(500, error.length()));
    }

    public void markNoModel() {
        this.embeddingStatus = EmbeddingStatus.NO_MODEL;
        this.embeddingError = null;
    }

    public boolean isBuiltIn() {
        return source == Source.BUILT_IN;
    }

    public String name() { return name; }
    public String title() { return title; }
    public String content() { return content; }
    public Source source() { return source; }
    public boolean enabled() { return enabled; }
    public EmbeddingStatus embeddingStatus() { return embeddingStatus; }
    public String embeddingError() { return embeddingError; }
    public Instant embeddedAt() { return embeddedAt; }
    public Instant updatedAt() { return updatedAt; }
}
