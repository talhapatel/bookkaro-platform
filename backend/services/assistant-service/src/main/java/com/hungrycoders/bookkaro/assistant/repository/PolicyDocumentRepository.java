package com.hungrycoders.bookkaro.assistant.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

import com.hungrycoders.bookkaro.assistant.entity.PolicyDocumentEntity;
import com.hungrycoders.bookkaro.assistant.entity.PolicyDocumentEntity.EmbeddingStatus;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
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

    /** Documents waiting for the job: PENDING, or FAILED and their wait is over. Oldest first. */
    @Query("""
            select d.name from PolicyDocumentEntity d
            where d.embeddingStatus in :waiting and d.nextAttemptAt <= :now and d.embeddingAttempts < :maxAttempts
            order by d.nextAttemptAt
            """)
    List<String> findDue(@Param("waiting") Collection<EmbeddingStatus> waiting, @Param("now") Instant now,
                         @Param("maxAttempts") int maxAttempts, Limit limit);

    /**
     * Takes one document for this worker: PENDING/FAILED -> EMBEDDING. Returns 1 if this worker got it,
     * 0 if another worker (or the Kafka listener) was faster. This "compare and set" means two pods never
     * embed the same document at the same time.
     */
    @Modifying(clearAutomatically = true)
    @Query("""
            update PolicyDocumentEntity d set d.embeddingStatus = :embedding, d.claimedAt = :now
            where d.name = :name and d.embeddingStatus in :waiting
              and d.nextAttemptAt <= :now and d.embeddingAttempts < :maxAttempts
            """)
    int claim(@Param("name") String name, @Param("now") Instant now,
              @Param("waiting") Collection<EmbeddingStatus> waiting, @Param("embedding") EmbeddingStatus embedding,
              @Param("maxAttempts") int maxAttempts);

    /** A worker that crashed mid-way leaves EMBEDDING behind: put those back to PENDING. */
    @Modifying(clearAutomatically = true)
    @Query("""
            update PolicyDocumentEntity d set d.embeddingStatus = :pending
            where d.embeddingStatus = :embedding and d.claimedAt < :before
            """)
    int releaseStuck(@Param("before") Instant before, @Param("embedding") EmbeddingStatus embedding,
                     @Param("pending") EmbeddingStatus pending);

    /** Embedded with another model (or before we stored the model): must be embedded again. */
    @Query("""
            select d from PolicyDocumentEntity d
            where d.embeddingStatus = :embedded and (d.embeddingModel is null or d.embeddingModel <> :model)
            """)
    List<PolicyDocumentEntity> findEmbeddedWithOtherModel(@Param("model") String model,
                                                          @Param("embedded") EmbeddingStatus embedded);
}
