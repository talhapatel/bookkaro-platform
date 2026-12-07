package com.hungrycoders.bookkaro.payment.gateway.stripe;

import com.hungrycoders.bookkaro.contracts.payment.PaymentMethod;
import com.hungrycoders.bookkaro.payment.config.PaymentProperties;
import com.hungrycoders.bookkaro.payment.gateway.PaymentGateway;
import com.hungrycoders.bookkaro.payment.gateway.Signatures;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Stripe Checkout in TEST mode (works from the UK / anywhere; cards like 4242 4242 4242 4242).
 *
 * <pre>
 * 1. server   POST /v1/checkout/sessions (form-encoded)  -> {id: cs_test_..., url}   (start)
 * 2. browser  is REDIRECTED to url (Stripe's hosted page), customer pays
 * 3. Stripe   redirects back to success_url; our page asks the server to refresh      (fetchStatus)
 * 4. Stripe   POSTs a webhook "checkout.session.completed" with a Stripe-Signature header (verifyWebhook)
 * </pre>
 * Docs: https://docs.stripe.com/checkout/quickstart  ·  https://docs.stripe.com/webhooks
 */
@Component
public class StripeGateway implements PaymentGateway {

    /** Reject webhooks older than 5 minutes: stops attackers replaying an old, validly signed request. */
    static final long WEBHOOK_TOLERANCE_SECONDS = 300;

    private final PaymentProperties.Stripe config;
    private final String publicUrl;
    private final RestClient http;
    private final Clock clock;

    public StripeGateway(RestClient.Builder builder, PaymentProperties properties, Clock clock) {
        this.config = properties.stripe();
        this.publicUrl = properties.publicUrl();
        this.clock = clock;
        this.http = builder.clone()
                .baseUrl(config.baseUrl())
                .defaultHeaders(h -> {
                    if (config.configured()) h.setBearerAuth(config.secretKey());
                })
                .build();
    }

    @Override
    public String name() {
        return "stripe";
    }

    @Override
    public boolean supports(PaymentMethod method) {
        return method == PaymentMethod.STRIPE;
    }

    @Override
    public boolean isConfigured() {
        return config.configured();
    }

    @Override
    public PaymentOption option() {
        return new PaymentOption(PaymentMethod.STRIPE, "Stripe (test mode)", "redirect",
                "Card 4242 4242 4242 4242, any future expiry, any CVC");
    }

    @Override
    @SuppressWarnings("unchecked")
    public CheckoutStart start(CheckoutRequest request) {
        String back = publicUrl + "/checkout/" + request.bookingId() + "?provider=stripe&paymentId=" + request.paymentId();
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("mode", "payment");
        form.add("client_reference_id", String.valueOf(request.paymentId()));
        form.add("success_url", back);
        form.add("cancel_url", back + "&cancelled=true");
        form.add("line_items[0][quantity]", "1");
        form.add("line_items[0][price_data][currency]", config.currency());
        form.add("line_items[0][price_data][unit_amount]", String.valueOf(request.amountInPaise()));
        form.add("line_items[0][price_data][product_data][name]", "BookKaro tickets " + request.bookingRef());
        form.add("metadata[paymentId]", String.valueOf(request.paymentId()));
        form.add("metadata[bookingId]", String.valueOf(request.bookingId()));
        form.add("payment_intent_data[metadata][paymentId]", String.valueOf(request.paymentId()));
        form.add("expires_at", String.valueOf(clock.instant().getEpochSecond() + 31 * 60)); // Stripe minimum is 30 min

        Map<String, Object> session = http.post().uri("/v1/checkout/sessions")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .body(Map.class);
        String sessionId = String.valueOf(session.get("id"));
        Map<String, Object> client = new LinkedHashMap<>();
        client.put("provider", "stripe");
        client.put("sessionId", sessionId);
        client.put("redirectUrl", session.get("url"));
        return new CheckoutStart.RequiresCustomerAction(sessionId, client);
    }

    @Override
    @SuppressWarnings("unchecked")
    public ProviderStatus fetchStatus(String sessionId) {
        Map<String, Object> session = http.get().uri("/v1/checkout/sessions/{id}", sessionId).retrieve().body(Map.class);
        return statusOf(session);
    }

    /** Shared by fetchStatus and the webhook handler. */
    public static ProviderStatus statusOf(Map<String, Object> session) {
        if ("paid".equals(session.get("payment_status"))) {
            return ProviderStatus.succeeded(String.valueOf(session.get("payment_intent")));
        }
        if ("expired".equals(session.get("status"))) return ProviderStatus.failed("Stripe checkout expired");
        return ProviderStatus.pending();
    }

    @Override
    @SuppressWarnings("unchecked")
    public GatewayResult refund(String paymentIntentId, BigDecimal amount) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("payment_intent", paymentIntentId);
        form.add("amount", String.valueOf(amount.multiply(BigDecimal.valueOf(100)).setScale(0, RoundingMode.HALF_UP).longValueExact()));
        Map<String, Object> refund = http.post().uri("/v1/refunds")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .body(Map.class);
        return GatewayResult.ok(String.valueOf(refund.get("id")));
    }

    /**
     * Stripe-Signature: "t=1700000000,v1=5257a8...,v1=..." -> HMAC_SHA256(secret, t + "." + rawBody) must
     * equal one of the v1 values, and t must be recent.
     */
    public boolean verifyWebhook(String rawBody, String signatureHeader) {
        if (config.webhookSecret() == null || config.webhookSecret().isBlank() || signatureHeader == null) return false;
        String timestamp = null;
        List<String> signatures = new ArrayList<>();
        for (String part : signatureHeader.split(",")) {
            String[] kv = part.trim().split("=", 2);
            if (kv.length != 2) continue;
            if (kv[0].equals("t")) timestamp = kv[1];
            if (kv[0].equals("v1")) signatures.add(kv[1]);
        }
        if (timestamp == null || signatures.isEmpty()) return false;
        long age;
        try {
            age = Math.abs(clock.instant().getEpochSecond() - Long.parseLong(timestamp));
        } catch (NumberFormatException e) {
            return false;
        }
        if (age > WEBHOOK_TOLERANCE_SECONDS) return false;
        String expected = Signatures.hmacSha256Hex(config.webhookSecret(), timestamp + "." + rawBody);
        return signatures.stream().anyMatch(s -> Signatures.matches(expected, s));
    }
}
