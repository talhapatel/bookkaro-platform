package com.hungrycoders.bookkaro.assistant.rag;

/** A chunk plus how relevant it is to the question (0..1). */
public record RetrievedChunk(PolicyChunk chunk, double score) {
}
