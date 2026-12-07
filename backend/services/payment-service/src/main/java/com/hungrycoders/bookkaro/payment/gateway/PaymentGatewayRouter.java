package com.hungrycoders.bookkaro.payment.gateway;

import com.hungrycoders.bookkaro.common.error.BookKaroException;
import com.hungrycoders.bookkaro.common.error.ErrorCode;
import com.hungrycoders.bookkaro.contracts.payment.PaymentMethod;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;
import java.util.function.Supplier;

/**
 * Picks the gateway for a payment method (<b>Strategy</b> selection) and protects every call with a
 * <b>Circuit Breaker</b>: when a provider is down we fail fast ("try UPI instead") instead of making
 * every customer wait for a timeout. This class is a <b>Decorator</b> around the real gateways.
 */
@Component
public class PaymentGatewayRouter {

    private final List<PaymentGateway> gateways;
    private final CircuitBreakerRegistry breakers;

    PaymentGatewayRouter(List<PaymentGateway> gateways, CircuitBreakerRegistry breakers) {
        this.gateways = gateways;
        this.breakers = breakers;
    }

    public PaymentGateway gatewayFor(PaymentMethod method) {
        return gateways.stream().filter(g -> g.supports(method) && g.isConfigured()).findFirst()
                .orElseThrow(() -> BookKaroException.badRequest("Payment method " + method + " is not available"));
    }

    public PaymentGateway gatewayNamed(String name) {
        return gateways.stream().filter(g -> g.name().equals(name)).findFirst()
                .orElseThrow(() -> new IllegalStateException("Unknown gateway " + name));
    }

    /** What the checkout page may offer: only providers whose keys are configured. */
    public List<PaymentGateway.PaymentOption> availableOptions() {
        return gateways.stream().filter(PaymentGateway::isConfigured).map(PaymentGateway::option)
                .sorted(java.util.Comparator.comparing(o -> o.method().ordinal())).toList();
    }

    public PaymentGateway.CheckoutStart start(PaymentGateway gateway, PaymentGateway.CheckoutRequest request) {
        return protect(gateway, () -> gateway.start(request));
    }

    public PaymentGateway.ProviderStatus fetchStatus(PaymentGateway gateway, String providerOrderId) {
        return protect(gateway, () -> gateway.fetchStatus(providerOrderId));
    }

    public PaymentGateway.GatewayResult refund(PaymentGateway gateway, String reference, BigDecimal amount) {
        return protect(gateway, () -> gateway.refund(reference, amount));
    }

    private <T> T protect(PaymentGateway gateway, Supplier<T> call) {
        CircuitBreaker breaker = breakers.circuitBreaker("payment-" + gateway.name());
        try {
            return breaker.executeSupplier(call);
        } catch (CallNotPermittedException open) {
            throw new BookKaroException(ErrorCode.DEPENDENCY_UNAVAILABLE,
                    "Payments via " + gateway.name() + " are temporarily unavailable. Please try another method.");
        }
    }
}
