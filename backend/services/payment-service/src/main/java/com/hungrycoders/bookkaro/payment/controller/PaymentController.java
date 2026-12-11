package com.hungrycoders.bookkaro.payment.controller;

import com.hungrycoders.bookkaro.common.idempotency.IdempotencyService;
import com.hungrycoders.bookkaro.common.security.AuthenticatedUser;
import com.hungrycoders.bookkaro.contracts.payment.PaymentMethod;
import com.hungrycoders.bookkaro.payment.service.PaymentService;
import com.hungrycoders.bookkaro.payment.dto.PaymentView;
import com.hungrycoders.bookkaro.payment.gateway.PaymentGateway;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/payments")
class PaymentController {

    private final PaymentService payments;
    private final IdempotencyService idempotency;

    PaymentController(PaymentService payments, IdempotencyService idempotency) {
        this.payments = payments;
        this.idempotency = idempotency;
    }

    /** Enabled payment methods; Razorpay and Stripe appear only when configured. */
    @GetMapping("/options")
    List<PaymentGateway.PaymentOption> options() {
        return payments.options();
    }

    /**
     * Pays for a held booking. CARD and UPI (test provider) return SUCCEEDED or FAILED; RAZORPAY and STRIPE return
     * INITIATED with a {@code checkout} object for the browser. The booking is confirmed via PaymentSucceeded.
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    PaymentView pay(@AuthenticationPrincipal AuthenticatedUser user,
                    @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
                    @Valid @RequestBody PayRequest request) {
        // fingerprint excludes the card number
        var fingerprint = new PayRequest(request.bookingId(), request.method(), null, request.upiId());
        return idempotency.execute(user.id(), idempotencyKey, fingerprint, PaymentView.class,
                () -> payments.pay(user.id(), request.bookingId(), request.method(), request.cardNumber(),
                        request.upiId()));
    }

    /** Razorpay checkout result, forwarded by the frontend. */
    @PostMapping("/{paymentId}/razorpay/verify")
    PaymentView verifyRazorpay(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long paymentId,
                               @Valid @RequestBody RazorpayCallback callback) {
        return payments.verifyRazorpay(user.id(), paymentId, callback.razorpayOrderId(), callback.razorpayPaymentId(),
                callback.razorpaySignature());
    }

    /** Refreshes the status from the provider (after the Stripe redirect or on demand). */
    @PostMapping("/{paymentId}/refresh")
    PaymentView refresh(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long paymentId) {
        return payments.refresh(user.id(), paymentId);
    }

    @GetMapping
    List<PaymentView> forBooking(@AuthenticationPrincipal AuthenticatedUser user, @RequestParam long bookingId) {
        return payments.forBooking(user.id(), bookingId);
    }

    record PayRequest(@NotNull Long bookingId, @NotNull PaymentMethod method,
                      @Size(max = 23) String cardNumber, @Size(max = 80) String upiId) {
    }

    record RazorpayCallback(@NotBlank String razorpayOrderId, @NotBlank String razorpayPaymentId,
                            @NotBlank String razorpaySignature) {
    }
}
