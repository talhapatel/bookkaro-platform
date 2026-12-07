package com.hungrycoders.bookkaro.it;

import com.hungrycoders.bookkaro.contracts.booking.BookingCancelled;
import com.hungrycoders.bookkaro.contracts.payment.PaymentFailed;
import com.hungrycoders.bookkaro.contracts.payment.PaymentSucceeded;

import com.hungrycoders.bookkaro.payment.gateway.Signatures;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Razorpay and Stripe hosted checkouts end to end - against {@link FakePaymentProviders} instead of the internet.
 * Covers the three ways a hosted payment can finish: signed browser callback, signed webhook, status refresh.
 */
class HostedPaymentIT extends IntegrationTest {

    @org.springframework.beans.factory.annotation.Autowired
    FakeBookingService bookings;

    static final FakePaymentProviders PROVIDERS = new FakePaymentProviders();

    @DynamicPropertySource
    static void providers(DynamicPropertyRegistry registry) {
        registry.add("bookkaro.payments.razorpay.key-id", () -> "rzp_test_it");
        registry.add("bookkaro.payments.razorpay.key-secret", () -> "it_key_secret");
        registry.add("bookkaro.payments.razorpay.webhook-secret", () -> "it_webhook_secret");
        registry.add("bookkaro.payments.razorpay.base-url", PROVIDERS::baseUrl);
        registry.add("bookkaro.payments.stripe.secret-key", () -> "sk_test_it");
        registry.add("bookkaro.payments.stripe.webhook-secret", () -> "whsec_it");
        registry.add("bookkaro.payments.stripe.base-url", PROVIDERS::baseUrl);
    }

    @Test
    void optionsListTheConfiguredProviders() throws Exception {
        getAs(customerToken(), "/api/v1/payments/options")
                .andExpect(jsonPath("$[*].method").value(org.hamcrest.Matchers.contains("CARD", "UPI", "RAZORPAY", "STRIPE")));
    }

    @Test
    void razorpayPopupFlowWithSignatureVerificationAndRefund() throws Exception {
        String token = customerToken();
        long bookingId = bookings.newBooking(userIdOf(token), "670.80", false);

        var started = postAs(token, "/api/v1/payments", "{\"bookingId\":%d,\"method\":\"RAZORPAY\"}".formatted(bookingId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("INITIATED"))
                .andExpect(jsonPath("$.checkout.provider").value("razorpay"))
                .andExpect(jsonPath("$.checkout.keyId").value("rzp_test_it"));
        long paymentId = readLong(started, "$.id");
        String orderId = read(started, "$.checkout.orderId");

        // clicking "Pay" again reopens the SAME Razorpay order instead of creating a second one
        postAs(token, "/api/v1/payments", "{\"bookingId\":%d,\"method\":\"RAZORPAY\"}".formatted(bookingId))
                .andExpect(jsonPath("$.id").value(paymentId));

        // a forged callback is rejected
        String verifyUrl = "/api/v1/payments/" + paymentId + "/razorpay/verify";
        postAs(token, verifyUrl, callback(orderId, "pay_1", "forged")).andExpect(status().isBadRequest());

        // the genuine callback (what Razorpay Checkout gives the browser) confirms the booking
        String signature = Signatures.hmacSha256Hex("it_key_secret", orderId + "|pay_1");
        postAs(token, verifyUrl, callback(orderId, "pay_1", signature))
                .andExpect(jsonPath("$.status").value("SUCCEEDED"))
                .andExpect(jsonPath("$.providerReference").value("pay_1"));
        assertPaymentSucceededEventFor(bookingId);

        // booking-service says the customer cancelled -> refund through the Razorpay API, in paise
        receive(new BookingCancelled(java.util.UUID.randomUUID(), Instant.now(), bookingId, "BK" + bookingId,
                userIdOf(token), true, new java.math.BigDecimal("335.40"), "Cancelled by customer"));
        await().atMost(Duration.ofSeconds(10)).until(() ->
                PROVIDERS.refundCalls.stream().anyMatch(call -> call.startsWith("razorpay:pay_1:")));
    }

    @Test
    void razorpayWebhookConfirmsEvenIfTheBrowserNeverCallsBack() throws Exception {
        String token = customerToken();
        long bookingId = bookings.newBooking(userIdOf(token), "670.80", false);
        String orderId = read(postAs(token, "/api/v1/payments", "{\"bookingId\":%d,\"method\":\"RAZORPAY\"}".formatted(bookingId)),
                "$.checkout.orderId");
        String webhook = """
                {"event":"payment.captured","payload":{"payment":{"entity":{"id":"pay_wh","order_id":"%s","status":"captured"}}}}"""
                .formatted(orderId);

        // unsigned webhook -> rejected (anyone can reach this public URL!)
        mvc.perform(post("/api/v1/webhooks/razorpay").contentType(MediaType.APPLICATION_JSON).content(webhook)
                .header("X-Razorpay-Signature", "nope")).andExpect(status().isBadRequest());

        mvc.perform(post("/api/v1/webhooks/razorpay").contentType(MediaType.APPLICATION_JSON).content(webhook)
                        .header("X-Razorpay-Signature", Signatures.hmacSha256Hex("it_webhook_secret", webhook)))
                .andExpect(status().isOk());
        assertPaymentSucceededEventFor(bookingId);

        // the provider retries webhooks: a duplicate must change nothing
        mvc.perform(post("/api/v1/webhooks/razorpay").contentType(MediaType.APPLICATION_JSON).content(webhook)
                        .header("X-Razorpay-Signature", Signatures.hmacSha256Hex("it_webhook_secret", webhook)))
                .andExpect(status().isOk());
        getAs(token, "/api/v1/payments?bookingId=" + bookingId).andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void stripeRedirectFlowFinishesOnRefresh() throws Exception {
        String token = customerToken();
        long bookingId = bookings.newBooking(userIdOf(token), "670.80", false);
        var started = postAs(token, "/api/v1/payments", "{\"bookingId\":%d,\"method\":\"STRIPE\"}".formatted(bookingId))
                .andExpect(jsonPath("$.checkout.redirectUrl").value(org.hamcrest.Matchers.startsWith("https://checkout.stripe.test/")));
        long paymentId = readLong(started, "$.id");
        String sessionId = read(started, "$.checkout.sessionId");

        // customer came back but has not paid yet -> still waiting
        postAs(token, "/api/v1/payments/" + paymentId + "/refresh", null).andExpect(jsonPath("$.status").value("INITIATED"));

        PROVIDERS.stripeSessionStatus.put(sessionId, "paid");
        postAs(token, "/api/v1/payments/" + paymentId + "/refresh", null)
                .andExpect(jsonPath("$.status").value("SUCCEEDED"))
                .andExpect(jsonPath("$.providerReference").value("pi_for_" + sessionId));
        assertPaymentSucceededEventFor(bookingId);
    }

    @Test
    void stripeWebhookForAnExpiredSessionFailsThePayment() throws Exception {
        String token = customerToken();
        long bookingId = bookings.newBooking(userIdOf(token), "670.80", false);
        var started = postAs(token, "/api/v1/payments", "{\"bookingId\":%d,\"method\":\"STRIPE\"}".formatted(bookingId));
        long paymentId = readLong(started, "$.id");
        String sessionId = read(started, "$.checkout.sessionId");

        String event = "{\"id\":\"evt_1\",\"type\":\"checkout.session.expired\",\"data\":{\"object\":"
                + FakePaymentProviders.sessionJson(sessionId, "expired") + "}}";
        long t = Instant.now().getEpochSecond();
        String header = "t=" + t + ",v1=" + Signatures.hmacSha256Hex("whsec_it", t + "." + event);
        mvc.perform(post("/api/v1/webhooks/stripe").contentType(MediaType.APPLICATION_JSON).content(event)
                .header("Stripe-Signature", header)).andExpect(status().isOk());

        getAs(token, "/api/v1/payments?bookingId=" + bookingId)
                .andExpect(jsonPath("$[0].id").value(paymentId))
                .andExpect(jsonPath("$[0].status").value("FAILED"));
        // booking-service hears PaymentFailed and keeps the seats held, so the customer can pay another way
        assertThat(publishedEvents(PaymentFailed.class)).anyMatch(json -> json.contains("\"bookingId\":" + bookingId));
    }

    private void assertPaymentSucceededEventFor(long bookingId) {
        assertThat(publishedEvents(PaymentSucceeded.class)).anyMatch(json -> json.contains("\"bookingId\":" + bookingId));
    }

    private static String callback(String orderId, String paymentId, String signature) {
        return "{\"razorpayOrderId\":\"%s\",\"razorpayPaymentId\":\"%s\",\"razorpaySignature\":\"%s\"}"
                .formatted(orderId, paymentId, signature);
    }
}
