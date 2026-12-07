package com.hungrycoders.bookkaro;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * payment-service: payment gateways (sandbox card/UPI, Razorpay, Stripe), webhooks, refunds.
 *
 * <p>This class sits in the ROOT package {@code com.hungrycoders.bookkaro} on purpose: component scanning then
 * finds this service's own code ({@code ...payment}) AND the shared building blocks of the common library
 * ({@code ...common}) - and nothing else, because no other service's code is on the classpath.
 */
@SpringBootApplication
public class PaymentServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(PaymentServiceApplication.class, args);
    }
}
