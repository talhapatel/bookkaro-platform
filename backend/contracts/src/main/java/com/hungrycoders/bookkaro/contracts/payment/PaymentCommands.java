package com.hungrycoders.bookkaro.contracts.payment;

import java.math.BigDecimal;

/**
 * Payment operations other services may trigger. Only the AI assistant uses it today, and only AFTER the
 * customer pressed "Confirm" - the model itself never decides to move money.
 */
public interface PaymentCommands {

    /** Pays with the sandbox test card (4111 1111 1111 1111). Instant, no real money. */
    PaymentOutcome payWithSandboxCard(long userId, long bookingId);

    record SandboxPaymentRequest(long userId, long bookingId) {
    }

    record PaymentOutcome(long paymentId, boolean succeeded, BigDecimal amount, String message) {
    }
}
