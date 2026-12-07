package com.hungrycoders.bookkaro.payment.config;

import com.hungrycoders.bookkaro.common.security.PublicEndpoints;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
@EnableConfigurationProperties(PaymentProperties.class)
class PaymentConfig {

    /**
     * Webhooks are called by Razorpay/Stripe servers, which have no JWT. They are authenticated by their
     * HMAC signature instead (checked in PaymentWebhookController), so they must be "public" for Spring Security.
     */
    @Bean
    PublicEndpoints paymentWebhookEndpoints() {
        return () -> List.of(PublicEndpoints.Rule.post("/api/v1/webhooks/**"));
    }
}
