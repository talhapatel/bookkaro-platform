package com.hungrycoders.bookkaro.assistant.rag;

import java.util.List;

/**
 * The "R" in RAG. <b>Strategy</b> with two implementations:
 * <ul>
 *   <li>{@link PgVectorKnowledgeBase} - semantic search with embeddings in Postgres/pgvector</li>
 *   <li>{@link KeywordKnowledgeBase} - TF-IDF keyword search, needs no AI model (fallback / tests)</li>
 * </ul>
 */
public interface PolicyKnowledgeBase {

    List<RetrievedChunk> search(String question, int topK);

    String strategyName();
}
