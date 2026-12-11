package com.hungrycoders.bookkaro.payment.gateway;

import com.hungrycoders.bookkaro.contracts.payment.PaymentMethod;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;

/**
 * Port for payment providers. Two modes are supported:
 * <ul>
 *   <li>instant (built-in card/UPI test provider): the result is known immediately</li>
 *   <li>hosted checkout (Razorpay, Stripe): the customer pays on the provider's page; the result arrives via
 *       the signed browser callback, a webhook, or {@link #fetchStatus}</li>
 * </ul>
 */
public interface PaymentGateway {

    String name();

    boolean supports(PaymentMethod method);

    /** False when the provider is not configured; it is then not offered at checkout. */
    default boolean isConfigured() {
        return true;
    }

    /** Label and test hint for the checkout page. */
    PaymentOption option();

    CheckoutStart start(CheckoutRequest request);

    /** Current status of a hosted checkout (refresh, webhook fallback, reconciliation). */
    default ProviderStatus fetchStatus(String providerOrderId) {
        return ProviderStatus.pending();
    }

    GatewayResult refund(String providerReference, BigDecimal amount);

    // --- types

    /** Checkout form input; fields used depend on the method. */
    record CheckoutRequest(long paymentId, long bookingId, String bookingRef, BigDecimal amount, PaymentMethod method,
                           String cardNumber, String upiId) {
        /** Amount in the smallest currency unit (paise). */
        public long amountInPaise() {
            return amount.multiply(BigDecimal.valueOf(100)).setScale(0, RoundingMode.HALF_UP).longValueExact();
        }
    }

    /** Either a final result or the data the browser needs to continue. */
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
