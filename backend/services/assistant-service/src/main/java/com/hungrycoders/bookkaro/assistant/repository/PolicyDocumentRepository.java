package com.hungrycoders.bookkaro.assistant.repository;

import java.util.List;

import com.hungrycoders.bookkaro.assistant.entity.PolicyDocumentEntity;
import com.hungrycoders.bookkaro.assistant.entity.PolicyDocumentEntity.EmbeddingStatus;
import org.springframework.data.jpa.repository.JpaRepository;

/** All policy documents, built-in and uploaded. */
public interface PolicyDocumentRepository extends JpaRepository<PolicyDocumentEntity, String> {

    List<PolicyDocumentEntity> findAllByOrderByName();

    List<PolicyDocumentEntity> findByEnabledTrueOrderByName();

    /** How many switched-on documents are NOT embedded yet (0 = vector search can be used). */
    long countByEnabledTrueAndEmbeddingStatusNot(EmbeddingStatus status);
}
