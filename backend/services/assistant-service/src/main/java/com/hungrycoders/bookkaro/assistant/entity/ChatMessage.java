package com.hungrycoders.bookkaro.assistant.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/** One saved message of a chat (user, assistant or a system note). */
@Entity
@Table(name = "chat_message", schema = "assistant")
public class ChatMessage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String conversationId;
    private int position;          // order inside the conversation
    private String messageType;    // USER, ASSISTANT or SYSTEM
    @Column(columnDefinition = "text")
    private String content;
    private Instant createdAt;

    protected ChatMessage() {
        // for JPA
    }

    public ChatMessage(String conversationId, int position, String messageType, String content, Instant createdAt) {
        this.conversationId = conversationId;
        this.position = position;
        this.messageType = messageType;
        this.content = content;
        this.createdAt = createdAt;
    }

    public String messageType() { return messageType; }
    public String content() { return content; }
}
