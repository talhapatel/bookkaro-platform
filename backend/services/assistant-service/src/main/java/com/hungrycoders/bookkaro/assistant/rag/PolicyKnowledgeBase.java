package com.hungrycoders.bookkaro.assistant.rag;

import java.util.List;

/**
 * Retrieval over policy chunks.
 * <ul>
 *   <li>{@link PgVectorKnowledgeBase}: embedding search in pgvector</li>
 *   <li>{@link KeywordKnowledgeBase}: TF-IDF keyword search, no model needed</li>
 * </ul>
 */
public interface PolicyKnowledgeBase {

    List<RetrievedChunk> search(String question, int topK);

    String strategyName();
}
