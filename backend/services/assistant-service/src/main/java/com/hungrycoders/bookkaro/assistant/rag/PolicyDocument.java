package com.hungrycoders.bookkaro.assistant.rag;

import java.time.Instant;
import java.util.List;

/**
 * A document the assistant can answer from.
 *
 * @param source BUILT_IN (shipped in the jar, read-only) or UPLOADED (added by an admin, stored in Postgres)
 */
public record PolicyDocument(String name, String title, Source source, String content, List<PolicyChunk> chunks,
                             Instant updatedAt) {

    public enum Source { BUILT_IN, UPLOADED }

    /** For lists: everything except the full text. */
    public Summary summary() {
        return new Summary(name, title, source, chunks.size(), content.length(), updatedAt);
    }

    public record Summary(String name, String title, Source source, int chunks, int characters, Instant updatedAt) {
    }
}
