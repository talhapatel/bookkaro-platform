package com.hungrycoders.bookkaro.assistant.repository;

import java.util.List;

import com.hungrycoders.bookkaro.assistant.entity.PolicyChunkVector;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Policy sections with their vectors. Rows belong to a document (foreign key, deleted with it).
 * The search itself is one SQL query using pgvector.
 */
public interface PolicyChunkVectorRepository extends JpaRepository<PolicyChunkVector, String> {

    @Modifying
    @Query("delete from PolicyChunkVector c where c.document = :document")
    void deleteByDocument(@Param("document") String document);

    /**
     * The sections closest in meaning to the question, from switched-on documents only.
     * {@code <=>} is pgvector's cosine distance (0 = same meaning), so similarity = 1 - distance.
     */
    @Query(value = """
            select c.id, c.document, c.title, c.section, c.content,
                   1 - (c.embedding <=> cast(:question as vector)) as score
            from assistant.policy_chunk c
            join assistant.policy_document d on d.name = c.document
            where c.model = :model and d.enabled
            order by c.embedding <=> cast(:question as vector)
            limit :limit
            """, nativeQuery = true)
    List<NearestChunk> findNearest(@Param("question") String questionVector, @Param("model") String model,
                                   @Param("limit") int limit);

    /** One row of {@link #findNearest}. */
    interface NearestChunk {
        String getId();
        String getDocument();
        String getTitle();
        String getSection();
        String getContent();
        double getScore();
    }
}
