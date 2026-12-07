package com.hungrycoders.bookkaro.assistant.rag;

/** One retrievable piece of a policy document (one "## section"). */
public record PolicyChunk(String id, String document, String title, String section, String content) {

    /** Text sent to the embedding model / keyword index: headings give the chunk its meaning. */
    public String indexText() {
        return title + " - " + section + "\n" + content;
    }

    public String citation() {
        return title + " > " + section;
    }
}
