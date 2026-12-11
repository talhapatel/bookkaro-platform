package com.hungrycoders.bookkaro.assistant.rag;

import org.springframework.stereotype.Service;

import java.util.List;

/**
 * The "R" in RAG: finds the policy sections that best match a question.
 * Uses keyword search (TF-IDF, see {@link KeywordKnowledgeBase}) over every built-in and uploaded document.
 * The index is rebuilt for each question: there are only a few dozen sections, and uploads show up at once.
 */
@Service
public class PolicyKnowledgeBase {

    private final PolicyDocumentService documents;

    PolicyKnowledgeBase(PolicyDocumentService documents) {
        this.documents = documents;
    }

    public List<RetrievedChunk> search(String question, int topK) {
        return new KeywordKnowledgeBase(documents.allChunks()).search(question, topK);
    }

    public String strategyName() {
        return "keyword-tfidf";
    }
}
