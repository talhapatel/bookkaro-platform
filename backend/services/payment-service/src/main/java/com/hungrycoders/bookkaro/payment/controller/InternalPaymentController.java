package com.hungrycoders.bookkaro.payment.controller;

import com.hungrycoders.bookkaro.contracts.payment.PaymentCommands;
import com.hungrycoders.bookkaro.contracts.payment.PaymentCommands.PaymentOutcome;
import com.hungrycoders.bookkaro.contracts.payment.PaymentCommands.SandboxPaymentRequest;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** INTERNAL API: the assistant's "Confirm & pay" (server side of {@code PaymentClient}). */
@RestController
@RequestMapping("/internal/v1/payments")
class InternalPaymentController {

    private final PaymentCommands payments;

    InternalPaymentController(PaymentCommands payments) {
        this.payments = payments;
    }

    @PostMapping("/sandbox-card")
    PaymentOutcome payWithSandboxCard(@RequestBody SandboxPaymentRequest request) {
        return payments.payWithSandboxCard(request.userId(), request.bookingId());
    }
}
