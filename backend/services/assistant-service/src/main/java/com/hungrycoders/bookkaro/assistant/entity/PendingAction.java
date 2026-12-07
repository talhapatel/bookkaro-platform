package com.hungrycoders.bookkaro.assistant.entity;

import java.time.Instant;
import java.util.UUID;

/**
 * Something the AI prepared that only the customer can approve - e.g. "pay Rs 560 for 2 seats".
 * It is the UI's "Confirm" card, and the reason the model can never move money on its own.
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
