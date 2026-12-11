package com.hungrycoders.bookkaro.payment.controller;

import com.hungrycoders.bookkaro.payment.service.PaymentService;
import com.hungrycoders.bookkaro.payment.gateway.PaymentGateway.ProviderStatus;
import com.hungrycoders.bookkaro.payment.gateway.razorpay.RazorpayGateway;
import com.hungrycoders.bookkaro.payment.gateway.stripe.StripeGateway;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;

/**
 * Provider webhooks. Signatures are verified over the raw body (hence the String parameter), handling is
 * idempotent because providers retry until they get a 2xx, and the response is returned quickly.
 */
@RestController
@RequestMapping("/api/v1/webhooks")
class PaymentWebhookController {

    private static final Logger log = LoggerFactory.getLogger(PaymentWebhookController.class);

    private final PaymentService payments;
    private final RazorpayGateway razorpay;
    private final StripeGateway stripe;
    private final ObjectMapper json;

    PaymentWebhookController(PaymentService payments, RazorpayGateway razorpay, StripeGateway stripe, ObjectMapper json) {
        this.payments = payments;
        this.razorpay = razorpay;
        this.stripe = stripe;
        this.json = json;
    }

    /** Razorpay dashboard (test mode) -> Webhooks: payment.captured, order.paid. */
    @PostMapping("/razorpay")
    ResponseEntity<Void> razorpay(@RequestBody String rawBody,
                                  @RequestHeader(name = "X-Razorpay-Signature", required = false) String signature) {
        if (!razorpay.verifyWebhook(rawBody, signature)) {
            log.warn("Rejected Razorpay webhook with invalid signature");
            return ResponseEntity.badRequest().build();
        }
        JsonNode event = json.readTree(rawBody);
        String type = event.path("event").asText();
        JsonNode payment = event.path("payload").path("payment").path("entity");
        if (("payment.captured".equals(type) || "order.paid".equals(type)) && !payment.isMissingNode()) {
            payments.completeByProviderOrder(payment.path("order_id").asText(),
                    ProviderStatus.succeeded(payment.path("id").asText()));
        }
        return ResponseEntity.ok().build();
    }

    /**
     * For local testing, "stripe listen --forward-to localhost:3000/api/v1/webhooks/stripe" prints the signing secret.
     */
    @PostMapping("/stripe")
    @SuppressWarnings("unchecked")
    ResponseEntity<Void> stripe(@RequestBody String rawBody,
                                @RequestHeader(name = "Stripe-Signature", required = false) String signature) {
        if (!stripe.verifyWebhook(rawBody, signature)) {
            log.warn("Rejected Stripe webhook with invalid signature");
            return ResponseEntity.badRequest().build();
        }
        Map<String, Object> event = json.readValue(rawBody, Map.class);
        String type = String.valueOf(event.get("type"));
        if (type.startsWith("checkout.session.")) {
            Map<String, Object> session = (Map<String, Object>) ((Map<String, Object>) event.get("data")).get("object");
            ProviderStatus status = "checkout.session.async_payment_failed".equals(type)
                    ? ProviderStatus.failed("Payment failed at Stripe")
                    : StripeGateway.statusOf(session);
            payments.completeByProviderOrder(String.valueOf(session.get("id")), status);
        }
        return ResponseEntity.ok().build();
    }
}
