package com.hungrycoders.bookkaro.assistant.controller;

import com.hungrycoders.bookkaro.assistant.service.AiModelService;
import com.hungrycoders.bookkaro.assistant.rag.PolicyDocument;
import com.hungrycoders.bookkaro.assistant.rag.PolicyDocumentService;
import com.hungrycoders.bookkaro.common.error.BookKaroException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Admin > AI & RAG: manage the documents the assistant answers from, and download local models. ROLE_ADMIN only. */
@RestController
@RequestMapping("/api/v1/admin/ai")
class AiAdminController {

    private final PolicyDocumentService documents;
    private final AiModelService models;

    AiAdminController(PolicyDocumentService documents, AiModelService models) {
        this.documents = documents;
        this.models = models;
    }

    @GetMapping("/documents")
    List<PolicyDocument.Summary> documents() {
        return documents.all().stream().map(PolicyDocument::summary).toList();
    }

    /** Full text + the chunks it was split into (what RAG actually retrieves). */
    @GetMapping("/documents/{name}")
    PolicyDocument document(@PathVariable String name) {
        return documents.find(name).orElseThrow(() -> BookKaroException.notFound("Document", name));
    }

    /** Create or replace an uploaded Markdown document. */
    @PutMapping("/documents/{name}")
    PolicyDocument.Summary save(@PathVariable String name, @Valid @RequestBody DocumentRequest request) {
        return documents.save(name, request.title(), request.content()).summary();
    }

    @DeleteMapping("/documents/{name}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable String name) {
        documents.delete(name);
    }

    @GetMapping("/models")
    List<AiModelService.ModelOption> models() {
        return models.models();
    }

    /** Starts "ollama pull" in the background; poll GET /models to see when it is installed. */
    @PostMapping("/models/download")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void download(@Valid @RequestBody DownloadRequest request) {
        models.download(request.model());
    }

    record DocumentRequest(@Size(max = 120) String title, @NotBlank @Size(max = 100_000) String content) {
    }

    record DownloadRequest(@NotBlank @Size(max = 80) String model) {
    }
}
