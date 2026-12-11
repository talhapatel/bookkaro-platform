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
 * Razorpay (test mode), called through RestClient without the SDK.
 * <pre>
 * 1. POST /v1/orders                         -> order_id        (start)
 * 2. browser opens Razorpay Checkout and pays
 * 3. browser receives payment_id, order_id, signature
 * 4. verify HMAC_SHA256(order_id + "|" + payment_id, key_secret)   (verifyPaymentSignature)
 * 5. webhook payment.captured, signed with the webhook secret       (verifyWebhook)
 * </pre>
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

        // Checkout parameters for the browser; key_id is public, key_secret stays on the server.
        Map<String, Object> client = new LinkedHashMap<>();
        client.put("provider", "razorpay");
        client.put("keyId", config.keyId());
        client.put("orderId", orderId);
        client.put("amount", request.amountInPaise());
        client.put("currency", "INR");
        client.put("description", "BookKaro booking " + request.bookingRef());
        return new CheckoutStart.RequiresCustomerAction(orderId, client);
    }

    /** Payments for an order; "captured" means the payment succeeded. */
    @Override
    @SuppressWarnings("unchecked")
    public ProviderStatus fetchStatus(String orderId) {
        Map<String, Object> response = http.get().uri("/v1/orders/{id}/payments", orderId).retrieve().body(Map.class);
        List<Map<String, Object>> items = (List<Map<String, Object>>) response.getOrDefault("items", List.of());
        for (Map<String, Object> payment : items) {
            if ("captured".equals(payment.get("status"))) return ProviderStatus.succeeded(String.valueOf(payment.get("id")));
        }
        // failed attempts are not final; the customer can retry within the same order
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

    /** The browser callback is trusted only after this check. */
    public boolean verifyPaymentSignature(String orderId, String razorpayPaymentId, String signature) {
        String expected = Signatures.hmacSha256Hex(config.keySecret(), orderId + "|" + razorpayPaymentId);
        return Signatures.matches(expected, signature);
    }

    /** Webhooks use a separate secret and are signed over the raw body. */
    public boolean verifyWebhook(String rawBody, String signatureHeader) {
        if (config.webhookSecret() == null || config.webhookSecret().isBlank()) return false;
        return Signatures.matches(Signatures.hmacSha256Hex(config.webhookSecret(), rawBody), signatureHeader);
    }
}
