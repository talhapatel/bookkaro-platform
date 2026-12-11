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

    /** How policies are searched, shown in the chat status. */
    public static final String STRATEGY = "keyword-tfidf";

    private final PolicyDocumentService documents;

    PolicyKnowledgeBase(PolicyDocumentService documents) {
        this.documents = documents;
    }

    public List<RetrievedChunk> search(String question, int topK) {
        return new KeywordKnowledgeBase(documents.allChunks()).search(question, topK);
    }

    /** The 1 or 2 sections that best answer the question (used by the chat's searchPolicies tool). */
    public List<RetrievedChunk> bestMatches(String question) {
        return keepBest(search(question, 3));
    }

    /** At most 2 sections, each scoring at least half of the best one. */
    static List<RetrievedChunk> keepBest(List<RetrievedChunk> found) {
        if (found.isEmpty()) return found;
        double best = found.getFirst().score();
        return found.stream().filter(r -> r.score() >= best * 0.5).limit(2).toList();
    }
}
