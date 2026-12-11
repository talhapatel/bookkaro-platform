package com.hungrycoders.bookkaro.assistant.rag;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import com.hungrycoders.bookkaro.assistant.entity.PolicyDocumentEntity;
import com.hungrycoders.bookkaro.assistant.entity.PolicyDocumentEntity.EmbeddingStatus;
import com.hungrycoders.bookkaro.assistant.entity.PolicyDocumentEntity.Source;

/**
 * A policy document as the admin page and the assistant see it.
 *
 * @param content       the original Markdown
 * @param chunks        its "## " sections, what the search looks through
 * @param enabled       false = the assistant ignores this document
 * @param vectors       how many sections have a vector in assistant.policy_chunk (from the join)
 * @param statusMessage one sentence for the admin page: what happened and what to do
 */
public record PolicyDocument(String name, String title, Source source, boolean enabled, String content,
                             List<PolicyChunk> chunks, EmbeddingStatus embeddingStatus, String embeddingModel,
                             String embeddingError, int embeddingAttempts, Instant embeddedAt, long vectors,
                             String statusMessage, Instant updatedAt) {

    /** @param embeddingModel the configured embedding model, or null when none is set up */
    static PolicyDocument from(PolicyDocumentEntity d, long vectors, String embeddingModel, Instant now) {
        List<PolicyChunk> chunks = PolicyDocumentLoader.chunk(d.name(), d.content());
        return new PolicyDocument(d.name(), d.title(), d.source(), d.enabled(), d.content(), chunks,
                d.embeddingStatus(), d.embeddingModel(), d.embeddingError(), d.embeddingAttempts(), d.embeddedAt(),
                vectors, describe(d, vectors, chunks.size(), embeddingModel, now), d.updatedAt());
    }

    /** What the admin sees next to the status badge. */
    static String describe(PolicyDocumentEntity d, long vectors, int sections, String embeddingModel, Instant now) {
        String status = switch (d.embeddingStatus()) {
            case PENDING -> embeddingModel == null
                    ? "Saved, not embedded: no embedding model is set up (AI_EMBEDDING_PROVIDER). "
                      + "The assistant finds it by keyword search."
                    : "Saved. Waiting for the embedding job (it runs within 30 seconds).";
            case EMBEDDING -> "Embedding now...";
            case EMBEDDED -> "Embedded: %d of %d sections have a vector (%s).".formatted(vectors, sections, d.embeddingModel());
            case FAILED -> d.willRetry()
                    ? "Embedding failed (try %d of %d): %s. Next try in about %d min."
                      .formatted(d.embeddingAttempts(), PolicyDocumentEntity.MAX_ATTEMPTS, d.embeddingError(),
                              Math.max(1, Duration.between(now, d.nextAttemptAt()).toMinutes()))
                    : "Embedding failed %d times: %s. Fix the setting, then click Re-embed."
                      .formatted(d.embeddingAttempts(), d.embeddingError());
        };
        return d.enabled() ? status : "Switched off: the assistant ignores it. " + status;
    }

    /** For lists: everything except the full text. */
    public Summary summary() {
        return new Summary(name, title, source, enabled, chunks.size(), vectors, embeddingStatus, embeddingModel,
                embeddingError, embeddingAttempts, embeddedAt, statusMessage, content.length(), updatedAt);
    }

    public record Summary(String name, String title, Source source, boolean enabled, int sections, long vectors,
                          EmbeddingStatus embeddingStatus, String embeddingModel, String embeddingError,
                          int embeddingAttempts, Instant embeddedAt, String statusMessage, int characters,
                          Instant updatedAt) {
    }
}
