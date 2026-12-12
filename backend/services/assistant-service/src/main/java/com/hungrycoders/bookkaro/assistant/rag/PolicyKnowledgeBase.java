package com.hungrycoders.bookkaro.assistant.rag;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * The "R" in RAG: finds the policy sections that best match a question.
 *
 * <ol>
 *   <li>Vector search ({@link PolicyVectorIndex}): finds sections by meaning, so "money back" finds "refund".</li>
 *   <li>Keyword search ({@link KeywordKnowledgeBase}) when no embedding model is set up or it fails:
 *       finds sections that share words with the question. The chat never breaks because of search.</li>
 * </ol>
 */
@Service
public class PolicyKnowledgeBase {

    private static final Logger log = LoggerFactory.getLogger(PolicyKnowledgeBase.class);

    private final PolicyDocumentService documents;
    private final PolicyVectorIndex vectors;

    PolicyKnowledgeBase(PolicyDocumentService documents, PolicyVectorIndex vectors) {
        this.documents = documents;
        this.vectors = vectors;
    }

    public List<RetrievedChunk> search(String question, int topK) {
        if (vectorSearchReady()) {
            try {
                List<RetrievedChunk> matches = vectors.search(question, topK);
                if (!matches.isEmpty()) return matches;
            } catch (RuntimeException e) {
                log.warn("Vector search failed, using keyword search: {}", e.toString());
            }
        }
        return new KeywordKnowledgeBase(documents.enabledChunks()).search(question, topK);
    }

    /** How policies are searched right now, shown in the chat status and on the admin page. */
    public String strategy() {
        if (vectorSearchReady()) return "vector (" + vectors.modelName() + ")";
        if (vectors.hasModel()) return "keyword-tfidf (some switched-on documents are not embedded yet)";
        return "keyword-tfidf (no embedding model set up)";
    }

    /** Vector search only when every switched-on document has its vectors, so it never misses one. */
    private boolean vectorSearchReady() {
        return vectors.hasModel() && documents.allEnabledEmbedded();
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
