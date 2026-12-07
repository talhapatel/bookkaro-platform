package com.hungrycoders.bookkaro.contracts.payment;

import com.hungrycoders.bookkaro.common.client.ServiceClient;

/** HTTP client for payment-service's internal API. Used by the assistant-service after the customer confirmed. */
public class PaymentClient implements PaymentCommands {

    private final ServiceClient http;

    public PaymentClient(ServiceClient http) {
        this.http = http;
    }

    @Override
    public PaymentOutcome payWithSandboxCard(long userId, long bookingId) {
        return http.post(PaymentOutcome.class, new SandboxPaymentRequest(userId, bookingId),
                "/internal/v1/payments/sandbox-card");
    }
}
