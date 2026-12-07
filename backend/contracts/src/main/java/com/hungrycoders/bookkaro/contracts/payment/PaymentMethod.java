package com.hungrycoders.bookkaro.contracts.payment;

/**
 * How the customer pays.
 * <ul>
 *   <li>{@code CARD}, {@code UPI} - built-in sandbox (mock) gateways: instant result, no account needed</li>
 *   <li>{@code RAZORPAY} - Razorpay Checkout popup in TEST mode (cards, UPI, netbanking, wallets)</li>
 *   <li>{@code STRIPE} - Stripe Checkout hosted page in TEST mode (redirect)</li>
 * </ul>
 */
public enum PaymentMethod {
    CARD,
    UPI,
    RAZORPAY,
    STRIPE
}
