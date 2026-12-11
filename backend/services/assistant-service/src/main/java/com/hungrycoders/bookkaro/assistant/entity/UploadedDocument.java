package com.hungrycoders.bookkaro.assistant.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/** A policy document an admin uploaded (Admin > AI & RAG). Markdown; each "## " section becomes a RAG chunk. */
@Entity
@Table(name = "policy_document", schema = "assistant")
public class UploadedDocument {

    @Id
    private String name;           // e.g. "food-and-beverages"
    private String title;
    @Column(columnDefinition = "text")
    private String content;
    private Instant createdAt;
    private Instant updatedAt;

    protected UploadedDocument() {
        // for JPA
    }

    public UploadedDocument(String name, Instant now) {
        this.name = name;
        this.createdAt = now;
    }

    public void update(String title, String content, Instant now) {
        this.title = title;
        this.content = content;
        this.updatedAt = now;
    }

    public String name() { return name; }
    public String title() { return title; }
    public String content() { return content; }
    public Instant updatedAt() { return updatedAt; }
}
