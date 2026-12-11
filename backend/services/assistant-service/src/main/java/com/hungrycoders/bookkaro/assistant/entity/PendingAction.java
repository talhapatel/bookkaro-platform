package com.hungrycoders.bookkaro.assistant.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * An action the assistant prepared that the user must confirm, e.g. "pay Rs 560 for 2 seats".
 * Shown as a Confirm card; the AI model cannot run it on its own.
 */
@Entity
@Table(name = "pending_action", schema = "assistant")
public class PendingAction {

    public enum Type { PAY_BOOKING, CANCEL_BOOKING }

    public enum Status { PENDING, RUNNING, DONE, FAILED, REJECTED, EXPIRED }

    @Id
    private UUID id;
    private long userId;
    private String conversationKey;
    @Enumerated(EnumType.STRING)
    private Type type;
    private long bookingId;
    @Column(columnDefinition = "text")
    private String summary;
    @Enumerated(EnumType.STRING)
    private Status status;
    @Column(columnDefinition = "text")
    private String result;
    private Instant expiresAt;
    private Instant createdAt;

    protected PendingAction() {
        // for JPA
    }

    public PendingAction(UUID id, long userId, String conversationKey, Type type, long bookingId, String summary,
                         Status status, String result, Instant expiresAt, Instant createdAt) {
        this.id = id;
        this.userId = userId;
        this.conversationKey = conversationKey;
        this.type = type;
        this.bookingId = bookingId;
        this.summary = summary;
        this.status = status;
        this.result = result;
        this.expiresAt = expiresAt;
        this.createdAt = createdAt;
    }

    public UUID id() { return id; }
    public long userId() { return userId; }
    public String conversationKey() { return conversationKey; }
    public Type type() { return type; }
    public long bookingId() { return bookingId; }
    public String summary() { return summary; }
    public Status status() { return status; }
    public String result() { return result; }
    public Instant expiresAt() { return expiresAt; }
    public Instant createdAt() { return createdAt; }

    public boolean isExpired(Instant now) {
        return expiresAt.isBefore(now);
    }

    public String confirmLabel() {
        return type == Type.PAY_BOOKING ? "Confirm & pay (sandbox card)" : "Yes, cancel booking";
    }

    public String rejectLabel() {
        return type == Type.PAY_BOOKING ? "Release seats" : "Keep booking";
    }
}
