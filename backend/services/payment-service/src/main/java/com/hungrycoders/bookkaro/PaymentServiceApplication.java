package com.hungrycoders.bookkaro;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * payment-service: payment gateways (sandbox card/UPI, Razorpay, Stripe), webhooks, refunds.
 *
 * <p>In the root package so component scanning picks up both this service and the common library.
 */
@SpringBootApplication
public class PaymentServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(PaymentServiceApplication.class, args);
    }
}
