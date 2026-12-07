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

    /** Which payment methods are switched on (Razorpay/Stripe appear only when their test keys are set). */
    @GetMapping("/options")
    List<PaymentGateway.PaymentOption> options() {
        return payments.options();
    }

    /**
     * Pay for a held booking.
     * <ul>
     *   <li>CARD / UPI (sandbox): the response is SUCCEEDED or FAILED right away.</li>
     *   <li>RAZORPAY / STRIPE: the response is INITIATED with a {@code checkout} object for the browser.</li>
     * </ul>
     * Either way the booking flips to CONFIRMED a moment later via the PaymentSucceeded event.
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    PaymentView pay(@AuthenticationPrincipal AuthenticatedUser user,
                    @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
                    @Valid @RequestBody PayRequest request) {
        // Fingerprint WITHOUT the card number, so it never gets stored anywhere.
        var fingerprint = new PayRequest(request.bookingId(), request.method(), null, request.upiId());
        return idempotency.execute(user.id(), idempotencyKey, fingerprint, PaymentView.class,
                () -> payments.pay(user.id(), request.bookingId(), request.method(), request.cardNumber(),
                        request.upiId()));
    }

    /** Called by our frontend with what Razorpay Checkout returned to the browser. */
    @PostMapping("/{paymentId}/razorpay/verify")
    PaymentView verifyRazorpay(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long paymentId,
                               @Valid @RequestBody RazorpayCallback callback) {
        return payments.verifyRazorpay(user.id(), paymentId, callback.razorpayOrderId(), callback.razorpayPaymentId(),
                callback.razorpaySignature());
    }

    /** Ask the provider for the latest status (used after the Stripe redirect, or a "check again" button). */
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
