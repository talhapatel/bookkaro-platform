package com.hungrycoders.bookkaro.payment.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Payment provider settings ("bookkaro.payments.*"). Keys come from environment variables, never from git.
 * A provider whose keys are blank is simply not offered to customers.
 *
 * @param publicUrl where the browser reaches the web app (Stripe redirects back here)
 */
@ConfigurationProperties(prefix = "bookkaro.payments")
public record PaymentProperties(String publicUrl, Razorpay razorpay, Stripe stripe) {

    public PaymentProperties {
        if (publicUrl == null || publicUrl.isBlank()) publicUrl = "http://localhost:3000";
        if (razorpay == null) razorpay = new Razorpay(null, null, null, null);
        if (stripe == null) stripe = new Stripe(null, null, null, null);
    }

    /** Keys from https://dashboard.razorpay.com (Test mode) -> Account & Settings -> API Keys / Webhooks. */
    public record Razorpay(String keyId, String keySecret, String webhookSecret, String baseUrl) {
        public Razorpay {
            if (baseUrl == null || baseUrl.isBlank()) baseUrl = "https://api.razorpay.com";
        }

        public boolean configured() {
            return keyId != null && !keyId.isBlank() && keySecret != null && !keySecret.isBlank();
        }
    }

    /** Keys from https://dashboard.stripe.com/test/apikeys ; webhook secret from "stripe listen" or Dashboard. */
    public record Stripe(String secretKey, String webhookSecret, String currency, String baseUrl) {
        public Stripe {
            if (currency == null || currency.isBlank()) currency = "inr";
            if (baseUrl == null || baseUrl.isBlank()) baseUrl = "https://api.stripe.com";
        }

        public boolean configured() {
            return secretKey != null && !secretKey.isBlank();
        }
    }
}
