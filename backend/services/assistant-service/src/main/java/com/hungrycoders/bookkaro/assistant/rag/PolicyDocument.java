package com.hungrycoders.bookkaro.assistant.rag;

import java.time.Instant;
import java.util.List;

import com.hungrycoders.bookkaro.assistant.entity.PolicyDocumentEntity;
import com.hungrycoders.bookkaro.assistant.entity.PolicyDocumentEntity.EmbeddingStatus;
import com.hungrycoders.bookkaro.assistant.entity.PolicyDocumentEntity.Source;

/**
 * A policy document as the admin page and the assistant see it.
 *
 * @param content   the original Markdown
 * @param chunks    its "## " sections, what the search looks through
 * @param enabled   false = the assistant ignores this document
 * @param vectors   how many sections are stored with a vector in assistant.policy_chunk
 */
public record PolicyDocument(String name, String title, Source source, boolean enabled, String content,
                             List<PolicyChunk> chunks, EmbeddingStatus embeddingStatus, String embeddingError,
                             Instant embeddedAt, long vectors, Instant updatedAt) {

    static PolicyDocument from(PolicyDocumentEntity entity, long vectors) {
        return new PolicyDocument(entity.name(), entity.title(), entity.source(), entity.enabled(), entity.content(),
                PolicyDocumentLoader.chunk(entity.name(), entity.content()), entity.embeddingStatus(),
                entity.embeddingError(), entity.embeddedAt(), vectors, entity.updatedAt());
    }

    /** For lists: everything except the full text. */
    public Summary summary() {
        return new Summary(name, title, source, enabled, chunks.size(), vectors, embeddingStatus, embeddingError,
                embeddedAt, content.length(), updatedAt);
    }

    public record Summary(String name, String title, Source source, boolean enabled, int sections, long vectors,
                          EmbeddingStatus embeddingStatus, String embeddingError, Instant embeddedAt,
                          int characters, Instant updatedAt) {
    }
}
