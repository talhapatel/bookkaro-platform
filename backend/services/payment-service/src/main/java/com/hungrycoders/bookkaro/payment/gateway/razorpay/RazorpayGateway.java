package com.hungrycoders.bookkaro.payment.gateway.razorpay;

import com.hungrycoders.bookkaro.contracts.payment.PaymentMethod;
import com.hungrycoders.bookkaro.payment.config.PaymentProperties;
import com.hungrycoders.bookkaro.payment.gateway.PaymentGateway;
import com.hungrycoders.bookkaro.payment.gateway.Signatures;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Razorpay in TEST mode (India's most used gateway - cards, UPI, netbanking, wallets).
 *
 * <pre>
 * 1. server   POST /v1/orders {amount in paise}            -> order_id      (start)
 * 2. browser  opens Razorpay Checkout with key_id + order_id; customer pays
 * 3. browser  receives {razorpay_payment_id, razorpay_order_id, razorpay_signature}
 * 4. server   verifies signature = HMAC_SHA256(order_id + "|" + payment_id, key_secret)  (verifyPaymentSignature)
 * 5. Razorpay also POSTs a webhook "payment.captured", signed with the WEBHOOK secret     (verifyWebhook)
 * </pre>
 * We call the REST API directly with Spring's RestClient (no SDK) so you can see every request.
 * Docs: https://razorpay.com/docs/payments/payment-gateway/web-integration/standard/
 */
@Component
public class RazorpayGateway implements PaymentGateway {

    private final PaymentProperties.Razorpay config;
    private final RestClient http;

    public RazorpayGateway(RestClient.Builder builder, PaymentProperties properties) {
        this.config = properties.razorpay();
        this.http = builder.clone()
                .baseUrl(config.baseUrl())
                .defaultHeaders(h -> {
                    if (config.configured()) h.setBasicAuth(config.keyId(), config.keySecret());
                })
                .build();
    }

    @Override
    public String name() {
        return "razorpay";
    }

    @Override
    public boolean supports(PaymentMethod method) {
        return method == PaymentMethod.RAZORPAY;
    }

    @Override
    public boolean isConfigured() {
        return config.configured();
    }

    @Override
    public PaymentOption option() {
        return new PaymentOption(PaymentMethod.RAZORPAY, "Razorpay (test mode)", "popup",
                "Card 4111 1111 1111 1111 (any CVV, future expiry) or UPI success@razorpay");
    }

    @Override
    @SuppressWarnings("unchecked")
    public CheckoutStart start(CheckoutRequest request) {
        Map<String, Object> order = http.post().uri("/v1/orders")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "amount", request.amountInPaise(),
                        "currency", "INR",
                        "receipt", request.bookingRef(),
                        "notes", Map.of("paymentId", String.valueOf(request.paymentId()),
                                "bookingId", String.valueOf(request.bookingId()))))
                .retrieve()
                .body(Map.class);
        String orderId = String.valueOf(order.get("id"));

        // Everything the browser needs to open Razorpay Checkout. key_id is PUBLIC; key_secret never leaves the server.
        Map<String, Object> client = new LinkedHashMap<>();
        client.put("provider", "razorpay");
        client.put("keyId", config.keyId());
        client.put("orderId", orderId);
        client.put("amount", request.amountInPaise());
        client.put("currency", "INR");
        client.put("description", "BookKaro booking " + request.bookingRef());
        return new CheckoutStart.RequiresCustomerAction(orderId, client);
    }

    /** Asks Razorpay for the payments made against an order. "captured" = money is ours. */
    @Override
    @SuppressWarnings("unchecked")
    public ProviderStatus fetchStatus(String orderId) {
        Map<String, Object> response = http.get().uri("/v1/orders/{id}/payments", orderId).retrieve().body(Map.class);
        List<Map<String, Object>> items = (List<Map<String, Object>>) response.getOrDefault("items", List.of());
        for (Map<String, Object> payment : items) {
            if ("captured".equals(payment.get("status"))) return ProviderStatus.succeeded(String.valueOf(payment.get("id")));
        }
        // "failed" attempts are not final: the customer may retry inside the same Razorpay order.
        return ProviderStatus.pending();
    }

    @Override
    @SuppressWarnings("unchecked")
    public GatewayResult refund(String razorpayPaymentId, BigDecimal amount) {
        long paise = amount.multiply(BigDecimal.valueOf(100)).setScale(0, RoundingMode.HALF_UP).longValueExact();
        Map<String, Object> refund = http.post().uri("/v1/payments/{id}/refund", razorpayPaymentId)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("amount", paise))
                .retrieve()
                .body(Map.class);
        return GatewayResult.ok(String.valueOf(refund.get("id")));
    }

    /** Step 4: the browser callback is only trusted after this check. */
    public boolean verifyPaymentSignature(String orderId, String razorpayPaymentId, String signature) {
        String expected = Signatures.hmacSha256Hex(config.keySecret(), orderId + "|" + razorpayPaymentId);
        return Signatures.matches(expected, signature);
    }

    /** Webhooks are signed with a DIFFERENT secret (set when you create the webhook) over the RAW request body. */
    public boolean verifyWebhook(String rawBody, String signatureHeader) {
        if (config.webhookSecret() == null || config.webhookSecret().isBlank()) return false;
        return Signatures.matches(Signatures.hmacSha256Hex(config.webhookSecret(), rawBody), signatureHeader);
    }
}
