package com.hungrycoders.bookkaro.assistant.rag;

/** Published after an admin uploads, replaces or deletes a policy document, so the vector index updates it. */
public record PolicyDocumentChanged(String name) {
}
