package com.hungrycoders.bookkaro.payment.gateway;

import com.hungrycoders.bookkaro.contracts.payment.PaymentMethod;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.UUID;

/** Sandbox UPI: "success@bookkaro" pays, "failure@bookkaro" is declined, anything else malformed fails. */
@Component
class MockUpiGateway implements PaymentGateway {

    @Override
    public String name() {
        return "mock-upi";
    }

    @Override
    public boolean supports(PaymentMethod method) {
        return method == PaymentMethod.UPI;
    }

    @Override
    public PaymentOption option() {
        return new PaymentOption(PaymentMethod.UPI, "UPI (sandbox)", "instant", "success@bookkaro pays, failure@bookkaro is declined");
    }

    @Override
    public CheckoutStart start(CheckoutRequest request) {
        return new CheckoutStart.Completed(charge(request));
    }

    private GatewayResult charge(CheckoutRequest request) {
        MockCardGateway.simulateNetworkLatency();
        String vpa = request.upiId() == null ? "" : request.upiId().trim().toLowerCase();
        if (!vpa.matches("[a-z0-9._-]{2,64}@[a-z]{2,32}")) return GatewayResult.declined("Invalid UPI id");
        if (vpa.startsWith("failure@")) return GatewayResult.declined("UPI request declined by customer");
        return GatewayResult.ok("upi_" + UUID.randomUUID().toString().substring(0, 12));
    }

    @Override
    public GatewayResult refund(String providerReference, BigDecimal amount) {
        MockCardGateway.simulateNetworkLatency();
        return GatewayResult.ok("rfnd_" + UUID.randomUUID().toString().substring(0, 12));
    }
}
