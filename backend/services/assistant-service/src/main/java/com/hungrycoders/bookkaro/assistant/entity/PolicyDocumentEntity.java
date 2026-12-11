package com.hungrycoders.bookkaro.assistant.entity;

import java.time.Duration;
import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * A policy document the assistant can use (table assistant.policy_document).
 * Holds the ORIGINAL Markdown (shown on the admin page), whether it is switched on, and where its embedding is.
 *
 * <pre>
 * PENDING ──job claims it──► EMBEDDING ──ok──► EMBEDDED
 *    ▲                           │
 *    └── wait 1, 2, 4, 8 min ◄── FAILED   (after 5 failures: wait for the "Re-embed" button)
 * </pre>
 */
@Entity
@Table(name = "policy_document", schema = "assistant")
public class PolicyDocumentEntity {

    public enum Source { BUILT_IN, UPLOADED }

    public enum EmbeddingStatus { PENDING, EMBEDDING, EMBEDDED, FAILED }

    /** After this many failures the job stops trying until an admin clicks "Re-embed". */
    public static final int MAX_ATTEMPTS = 5;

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

    private String embeddingModel;
    private String embeddingError;
    private int embeddingAttempts;
    private Instant nextAttemptAt;
    private Instant claimedAt;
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
        this.createdAt = now;
        waitForEmbedding(now);
    }

    /** New text: the vectors must be made again. */
    public void update(String title, String content, Instant now) {
        this.title = title;
        this.content = content;
        this.updatedAt = now;
        waitForEmbedding(now);
    }

    /** Back to PENDING with a fresh retry count (new text, the "Re-embed" button, or a new embedding model). */
    public void waitForEmbedding(Instant now) {
        this.embeddingStatus = EmbeddingStatus.PENDING;
        this.embeddingAttempts = 0;
        this.embeddingError = null;
        this.nextAttemptAt = now;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public void markEmbedded(String model, Instant now) {
        this.embeddingStatus = EmbeddingStatus.EMBEDDED;
        this.embeddingModel = model;
        this.embeddingError = null;
        this.embeddingAttempts = 0;
        this.embeddedAt = now;
    }

    /** Failed: try again later, waiting 1, 2, 4, 8 minutes (exponential backoff). */
    public void markFailed(String error, Instant now) {
        this.embeddingStatus = EmbeddingStatus.FAILED;
        this.embeddingAttempts++;
        this.embeddingError = error == null ? "unknown error" : error.substring(0, Math.min(500, error.length()));
        this.nextAttemptAt = now.plus(Duration.ofMinutes(1L << Math.min(embeddingAttempts - 1, 4)));
    }

    public boolean isBuiltIn() {
        return source == Source.BUILT_IN;
    }

    public boolean willRetry() {
        return embeddingStatus == EmbeddingStatus.FAILED && embeddingAttempts < MAX_ATTEMPTS;
    }

    public String name() { return name; }
    public String title() { return title; }
    public String content() { return content; }
    public Source source() { return source; }
    public boolean enabled() { return enabled; }
    public EmbeddingStatus embeddingStatus() { return embeddingStatus; }
    public String embeddingModel() { return embeddingModel; }
    public String embeddingError() { return embeddingError; }
    public int embeddingAttempts() { return embeddingAttempts; }
    public Instant nextAttemptAt() { return nextAttemptAt; }
    public Instant embeddedAt() { return embeddedAt; }
    public Instant updatedAt() { return updatedAt; }
}
