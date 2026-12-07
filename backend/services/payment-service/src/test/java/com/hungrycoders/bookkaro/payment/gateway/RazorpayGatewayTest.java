package com.hungrycoders.bookkaro.payment.gateway;

import com.hungrycoders.bookkaro.contracts.payment.PaymentMethod;
import com.hungrycoders.bookkaro.payment.config.PaymentProperties;
import com.hungrycoders.bookkaro.payment.gateway.PaymentGateway.CheckoutStart;
import com.hungrycoders.bookkaro.payment.gateway.razorpay.RazorpayGateway;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Tests the Razorpay adapter WITHOUT the internet: MockRestServiceServer plays Razorpay and checks
 * exactly what we send (URL, auth header, amount in paise).
 */
class RazorpayGatewayTest {

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer razorpayApi = MockRestServiceServer.bindTo(builder).build();
    private final RazorpayGateway gateway = new RazorpayGateway(builder, new PaymentProperties("http://localhost:3000",
            new PaymentProperties.Razorpay("rzp_test_key", "test_secret", "webhook_secret", "https://api.razorpay.com"), null));

    @Test
    void createsAnOrderInPaiseWithBasicAuth() {
        razorpayApi.expect(requestTo("https://api.razorpay.com/v1/orders"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Basic cnpwX3Rlc3Rfa2V5OnRlc3Rfc2VjcmV0")) // rzp_test_key:test_secret
                .andExpect(content().json("{\"amount\":67080,\"currency\":\"INR\",\"receipt\":\"BKTEST1234\"}"))
                .andRespond(withSuccess("{\"id\":\"order_ABC\",\"status\":\"created\"}", MediaType.APPLICATION_JSON));

        var start = gateway.start(new PaymentGateway.CheckoutRequest(9, 5, "BKTEST1234", new BigDecimal("670.80"),
                PaymentMethod.RAZORPAY, null, null));

        var action = (CheckoutStart.RequiresCustomerAction) start;
        assertThat(action.providerOrderId()).isEqualTo("order_ABC");
        assertThat(action.clientParams()).containsEntry("keyId", "rzp_test_key").containsEntry("amount", 67080L)
                .doesNotContainKey("keySecret");
        razorpayApi.verify();
    }

    @Test
    void capturedPaymentMeansSucceeded() {
        razorpayApi.expect(requestTo("https://api.razorpay.com/v1/orders/order_ABC/payments"))
                .andRespond(withSuccess("{\"items\":[{\"id\":\"pay_1\",\"status\":\"failed\"},{\"id\":\"pay_2\",\"status\":\"captured\"}]}",
                        MediaType.APPLICATION_JSON));

        var status = gateway.fetchStatus("order_ABC");

        assertThat(status.state()).isEqualTo(PaymentGateway.ProviderStatus.State.SUCCEEDED);
        assertThat(status.providerReference()).isEqualTo("pay_2");
    }

    @Test
    void verifiesTheCheckoutSignature() {
        // expected = HMAC_SHA256("order_ABC|pay_XYZ", "test_secret"), computed independently with Python
        String genuine = "15656b40fea6f2159b578efa459e969de9f5e223fb8a08393e274ac578d9d005";

        assertThat(gateway.verifyPaymentSignature("order_ABC", "pay_XYZ", genuine)).isTrue();
        assertThat(gateway.verifyPaymentSignature("order_ABC", "pay_OTHER", genuine)).isFalse();
        assertThat(gateway.verifyPaymentSignature("order_ABC", "pay_XYZ", "deadbeef")).isFalse();
    }

    @Test
    void refundsInPaise() {
        razorpayApi.expect(requestTo("https://api.razorpay.com/v1/payments/pay_2/refund"))
                .andExpect(content().json("{\"amount\":15000}"))
                .andRespond(withSuccess("{\"id\":\"rfnd_1\"}", MediaType.APPLICATION_JSON));

        assertThat(gateway.refund("pay_2", new BigDecimal("150.00")).reference()).isEqualTo("rfnd_1");
    }
}
