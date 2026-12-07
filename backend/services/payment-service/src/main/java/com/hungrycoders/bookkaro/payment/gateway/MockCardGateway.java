package com.hungrycoders.bookkaro.payment.gateway;

import com.hungrycoders.bookkaro.contracts.payment.PaymentMethod;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Sandbox card processor. Test cards (like Stripe/Razorpay test mode):
 * <ul>
 *   <li>4111 1111 1111 1111 - success</li>
 *   <li>4000 0000 0000 0002 - declined</li>
 *   <li>4000 0000 0000 9995 - insufficient funds</li>
 * </ul>
 */
@Component
class MockCardGateway implements PaymentGateway {

    @Override
    public String name() {
        return "mock-card";
    }

    @Override
    public boolean supports(PaymentMethod method) {
        return method == PaymentMethod.CARD;
    }

    @Override
    public PaymentOption option() {
        return new PaymentOption(PaymentMethod.CARD, "Card (sandbox)", "instant", "4111 1111 1111 1111 succeeds, 4000 0000 0000 0002 is declined");
    }

    @Override
    public CheckoutStart start(CheckoutRequest request) {
        return new CheckoutStart.Completed(charge(request));
    }

    private GatewayResult charge(CheckoutRequest request) {
        simulateNetworkLatency();
        String card = request.cardNumber() == null ? "" : request.cardNumber().replaceAll("\\s", "");
        return switch (card) {
            case "4000000000000002" -> GatewayResult.declined("Card declined by issuing bank");
            case "4000000000009995" -> GatewayResult.declined("Insufficient funds");
            default -> card.matches("\\d{12,19}")
                    ? GatewayResult.ok("card_" + UUID.randomUUID().toString().substring(0, 12))
                    : GatewayResult.declined("Invalid card number");
        };
    }

    @Override
    public GatewayResult refund(String providerReference, BigDecimal amount) {
        simulateNetworkLatency();
        return GatewayResult.ok("rfnd_" + UUID.randomUUID().toString().substring(0, 12));
    }

    static void simulateNetworkLatency() {
        try {
            Thread.sleep(250);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
