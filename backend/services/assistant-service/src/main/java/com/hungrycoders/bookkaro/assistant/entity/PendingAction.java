package com.hungrycoders.bookkaro.assistant.entity;

import java.time.Instant;
import java.util.UUID;

/**
 * An action the assistant prepared that the user must confirm, e.g. "pay Rs 560 for 2 seats".
 * Shown as a Confirm card; the model cannot execute it on its own.
 */
public record PendingAction(UUID id, long userId, String conversationKey, Type type, long bookingId, String summary,
                            Status status, String result, Instant expiresAt, Instant createdAt) {

    public enum Type { PAY_BOOKING, CANCEL_BOOKING }

    public enum Status { PENDING, RUNNING, DONE, FAILED, REJECTED, EXPIRED }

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
