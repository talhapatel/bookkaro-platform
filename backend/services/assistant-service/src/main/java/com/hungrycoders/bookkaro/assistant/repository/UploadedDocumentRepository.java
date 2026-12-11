package com.hungrycoders.bookkaro.assistant.repository;

import com.hungrycoders.bookkaro.assistant.entity.UploadedDocument;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface UploadedDocumentRepository extends JpaRepository<UploadedDocument, String> {

    List<UploadedDocument> findAllByOrderByName();
}
