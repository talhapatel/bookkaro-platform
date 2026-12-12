package com.hungrycoders.bookkaro.assistant.repository;

import java.util.List;

import com.hungrycoders.bookkaro.assistant.entity.PolicyDocumentEntity;
import com.hungrycoders.bookkaro.assistant.entity.PolicyDocumentEntity.EmbeddingStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** All policy documents, built-in and uploaded, and the queries the embedding job needs. */
public interface PolicyDocumentRepository extends JpaRepository<PolicyDocumentEntity, String> {

    // --- for the admin page

    /** Every document JOINED with its vector rows in policy_chunk (count = how many sections have a vector). */
    @Query("""
            select d as document, count(c) as vectors
            from PolicyDocumentEntity d
            left join PolicyChunkVector c on c.document = d.name
            group by d
            order by d.name
            """)
    List<DocumentWithVectors> findAllWithVectorCounts();

    interface DocumentWithVectors {
        PolicyDocumentEntity getDocument();
        long getVectors();
    }

    // --- for search

    List<PolicyDocumentEntity> findByEnabledTrueOrderByName();

    /** How many switched-on documents are NOT embedded (0 = vector search sees everything). */
    long countByEnabledTrueAndEmbeddingStatusNot(EmbeddingStatus status);

    // --- for the embedding job

    @Query("select d.name from PolicyDocumentEntity d where d.embeddingStatus in :statuses order by d.name")
    List<String> findNamesByStatus(@Param("statuses") List<EmbeddingStatus> statuses);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from PolicyDocumentEntity d where d.name = :name")
    java.util.Optional<PolicyDocumentEntity> lockDocument(@Param("name") String name);

    /** Embedded with another model (or before we stored the model): must be embedded again. */
    @Query("""
            select d from PolicyDocumentEntity d
            where d.embeddingStatus = :embedded and (d.embeddingModel is null or d.embeddingModel <> :model)
            """)
    List<PolicyDocumentEntity> findEmbeddedWithOtherModel(@Param("model") String model,
                                                          @Param("embedded") EmbeddingStatus embedded);
}
