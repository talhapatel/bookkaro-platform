package com.hungrycoders.bookkaro.assistant.controller;

import com.hungrycoders.bookkaro.assistant.service.AiModelService;
import com.hungrycoders.bookkaro.assistant.rag.PolicyDocument;
import com.hungrycoders.bookkaro.assistant.rag.PolicyDocumentService;
import com.hungrycoders.bookkaro.assistant.rag.PolicyKnowledgeBase;
import com.hungrycoders.bookkaro.common.error.BookKaroException;
import com.hungrycoders.bookkaro.assistant.rag.PolicyEmbeddingJob;
import com.hungrycoders.bookkaro.common.security.AuthenticatedUser;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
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
    private final PolicyKnowledgeBase policies;
    private final AiModelService models;
    private final PolicyEmbeddingJob embeddingJob;

    AiAdminController(PolicyDocumentService documents, PolicyKnowledgeBase policies, AiModelService models, PolicyEmbeddingJob embeddingJob) {
        this.embeddingJob = embeddingJob;
        this.documents = documents;
        this.policies = policies;
        this.models = models;
    }

    /** How policies are searched right now: vector or keyword (and why). */
    @GetMapping("/rag")
    RagStatus rag() {
        return new RagStatus(policies.strategy());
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

    /** Create or replace an uploaded Markdown document. Embedding runs in the background (status PENDING). */
    @PutMapping("/documents/{name}")
    PolicyDocument.Summary save(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable String name, @Valid @RequestBody DocumentRequest request) {
        documents.save(name, request.title(), request.content(), user.id());
        return summaryOf(name);
    }

    /** Switch a document on or off for the assistant. */
    @PatchMapping("/documents/{name}")
    PolicyDocument.Summary setEnabled(@PathVariable String name, @Valid @RequestBody EnabledRequest request) {
        documents.setEnabled(name, request.enabled());
        return summaryOf(name);
    }

    /** Embed the document again, e.g. after it FAILED. Runs the embedding worker immediately. */
    @PostMapping("/documents/{name}/embed")
    PolicyDocument.Summary reembed(@PathVariable String name) {
        documents.reembed(name);
        embeddingJob.embed(name);
        return summaryOf(name);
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

    private PolicyDocument.Summary summaryOf(String name) {
        return documents.find(name).map(PolicyDocument::summary)
                .orElseThrow(() -> BookKaroException.notFound("Document", name));
    }

    record RagStatus(String searchMode) {
    }

    record EnabledRequest(@NotNull Boolean enabled) {
    }

    record DocumentRequest(@Size(max = 120) String title, @NotBlank @Size(max = 100_000) String content) {
    }

    record DownloadRequest(@NotBlank @Size(max = 80) String model) {
    }
}
