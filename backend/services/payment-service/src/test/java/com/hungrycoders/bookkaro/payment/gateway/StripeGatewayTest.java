package com.hungrycoders.bookkaro.payment.gateway;

import com.hungrycoders.bookkaro.contracts.payment.PaymentMethod;
import com.hungrycoders.bookkaro.payment.config.PaymentProperties;
import com.hungrycoders.bookkaro.payment.gateway.PaymentGateway.CheckoutStart;
import com.hungrycoders.bookkaro.payment.gateway.stripe.StripeGateway;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class StripeGatewayTest {

    private static final String BODY = "{\"id\":\"evt_1\"}";
    // HMAC_SHA256("1700000000." + BODY, "whsec_test"), computed independently with Python
    private static final String SIGNATURE = "c89214b5b5da833daed6f0b8c5bb6bd58cea9022bd80ccc78230f3942d632925";

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer stripeApi = MockRestServiceServer.bindTo(builder).build();

    private StripeGateway gatewayAt(long epochSecond) {
        return new StripeGateway(builder, new PaymentProperties("http://localhost:3000", null,
                new PaymentProperties.Stripe("sk_test_123", "whsec_test", "inr", "https://api.stripe.com")),
                Clock.fixed(Instant.ofEpochSecond(epochSecond), ZoneOffset.UTC));
    }

    @Test
    void createsAHostedCheckoutSession() {
        var gateway = gatewayAt(1_700_000_000L);
        stripeApi.expect(requestTo("https://api.stripe.com/v1/checkout/sessions"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer sk_test_123"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_FORM_URLENCODED))
                .andExpect(content().formDataContains(java.util.Map.of(
                        "mode", "payment",
                        "line_items[0][price_data][currency]", "inr",
                        "line_items[0][price_data][unit_amount]", "67080",
                        "client_reference_id", "9")))
                .andRespond(withSuccess("{\"id\":\"cs_test_1\",\"url\":\"https://checkout.stripe.com/c/pay/cs_test_1\"}",
                        MediaType.APPLICATION_JSON));

        var action = (CheckoutStart.RequiresCustomerAction) gateway.start(new PaymentGateway.CheckoutRequest(9, 5,
                "BKTEST1234", new BigDecimal("670.80"), PaymentMethod.STRIPE, null, null));

        assertThat(action.providerOrderId()).isEqualTo("cs_test_1");
        assertThat(action.clientParams()).containsEntry("redirectUrl", "https://checkout.stripe.com/c/pay/cs_test_1");
        stripeApi.verify();
    }

    @Test
    void paidSessionMeansSucceeded() {
        var gateway = gatewayAt(1_700_000_000L);
        stripeApi.expect(requestTo("https://api.stripe.com/v1/checkout/sessions/cs_test_1"))
                .andRespond(withSuccess("{\"id\":\"cs_test_1\",\"status\":\"complete\",\"payment_status\":\"paid\",\"payment_intent\":\"pi_1\"}",
                        MediaType.APPLICATION_JSON));

        var status = gateway.fetchStatus("cs_test_1");

        assertThat(status.state()).isEqualTo(PaymentGateway.ProviderStatus.State.SUCCEEDED);
        assertThat(status.providerReference()).isEqualTo("pi_1");
    }

    @Test
    void acceptsOnlyFreshCorrectlySignedWebhooks() {
        String header = "t=1700000000,v1=" + SIGNATURE;

        assertThat(gatewayAt(1_700_000_100L).verifyWebhook(BODY, header)).isTrue();                    // 100s old: ok
        assertThat(gatewayAt(1_700_000_100L).verifyWebhook(BODY.replace("1", "2"), header)).isFalse(); // tampered body
        assertThat(gatewayAt(1_700_001_000L).verifyWebhook(BODY, header)).isFalse();                   // replayed later
        assertThat(gatewayAt(1_700_000_100L).verifyWebhook(BODY, "t=1700000000,v1=abc")).isFalse();    // wrong signature
        assertThat(gatewayAt(1_700_000_100L).verifyWebhook(BODY, null)).isFalse();
    }
}
