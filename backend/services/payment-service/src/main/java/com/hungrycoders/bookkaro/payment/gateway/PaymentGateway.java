package com.hungrycoders.bookkaro.payment.gateway;

import com.hungrycoders.bookkaro.contracts.payment.PaymentMethod;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;

/**
 * <b>Port</b> to an external payment provider (Hexagonal architecture). Our code talks to this interface;
 * every provider is an <b>Adapter</b> behind it.
 *
 * <p>Two kinds of provider exist in the real world, and this port supports both:
 * <ul>
 *   <li><b>Instant</b> (our mock card/UPI): the server charges and knows the result immediately.</li>
 *   <li><b>Hosted checkout</b> (Razorpay, Stripe): the server creates an "order"/"session", the CUSTOMER pays
 *       in the provider's popup/page, and we learn the result later - from the browser callback (verified
 *       with a signature), a webhook, or by asking the provider ({@link #fetchStatus}).</li>
 * </ul>
 */
public interface PaymentGateway {

    String name();

    boolean supports(PaymentMethod method);

    /** False when the provider's API keys are not configured - it is then hidden from customers. */
    default boolean isConfigured() {
        return true;
    }

    /** Short label + test hint for the checkout page. */
    PaymentOption option();

    CheckoutStart start(CheckoutRequest request);

    /** Ask the provider what happened to a hosted checkout (refresh button, webhooks fallback, reconciliation). */
    default ProviderStatus fetchStatus(String providerOrderId) {
        return ProviderStatus.pending();
    }

    GatewayResult refund(String providerReference, BigDecimal amount);

    // ------------------------------------------------------------------ data types

    /** What the customer entered on the checkout page (only some fields are used per method). */
    record CheckoutRequest(long paymentId, long bookingId, String bookingRef, BigDecimal amount, PaymentMethod method,
                           String cardNumber, String upiId) {
        /** Providers want integers in the smallest unit: Rs 670.80 -> 67080 paise. Never use floating point for money. */
        public long amountInPaise() {
            return amount.multiply(BigDecimal.valueOf(100)).setScale(0, RoundingMode.HALF_UP).longValueExact();
        }
    }

    /** Result of {@link #start}: either finished already, or the browser must do something. */
    sealed interface CheckoutStart {
        record Completed(GatewayResult result) implements CheckoutStart {
        }

        record RequiresCustomerAction(String providerOrderId, Map<String, Object> clientParams) implements CheckoutStart {
        }
    }

    record GatewayResult(boolean success, String reference, String failureReason) {
        public static GatewayResult ok(String reference) {
            return new GatewayResult(true, reference, null);
        }

        public static GatewayResult declined(String reason) {
            return new GatewayResult(false, null, reason);
        }
    }

    record ProviderStatus(State state, String providerReference, String failureReason) {
        public enum State { PENDING, SUCCEEDED, FAILED }

        public static ProviderStatus pending() {
            return new ProviderStatus(State.PENDING, null, null);
        }

        public static ProviderStatus succeeded(String reference) {
            return new ProviderStatus(State.SUCCEEDED, reference, null);
        }

        public static ProviderStatus failed(String reason) {
            return new ProviderStatus(State.FAILED, null, reason);
        }
    }

    record PaymentOption(PaymentMethod method, String label, String kind, String testHint) {
    }
}
