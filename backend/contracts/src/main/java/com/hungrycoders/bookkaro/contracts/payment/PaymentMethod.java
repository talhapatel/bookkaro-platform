package com.hungrycoders.bookkaro.contracts.payment;

/**
 * Payment method.
 * <ul>
 *   <li>{@code CARD}, {@code UPI}: built-in sandbox gateways, instant result</li>
 *   <li>{@code RAZORPAY}: Razorpay Checkout (test mode)</li>
 *   <li>{@code STRIPE}: Stripe Checkout hosted page (test mode)</li>
 * </ul>
 */
public enum PaymentMethod {
    CARD,
    UPI,
    RAZORPAY,
    STRIPE;

    public boolean isHostedCheckout() {
        return this == RAZORPAY || this == STRIPE;
    }
}
