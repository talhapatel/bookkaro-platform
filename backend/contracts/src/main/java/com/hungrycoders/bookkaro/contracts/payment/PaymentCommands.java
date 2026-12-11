package com.hungrycoders.bookkaro.contracts.payment;

import java.math.BigDecimal;

/** Payment operations for other services. Used by the assistant, only after the user confirms the action. */
public interface PaymentCommands {

    /** Pays with the sandbox test card (4111 1111 1111 1111). */
    PaymentOutcome payWithSandboxCard(long userId, long bookingId);

    record SandboxPaymentRequest(long userId, long bookingId) {
    }

    record PaymentOutcome(long paymentId, boolean succeeded, BigDecimal amount, String message) {
    }
}
