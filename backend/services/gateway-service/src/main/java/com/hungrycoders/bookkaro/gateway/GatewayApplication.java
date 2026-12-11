package com.hungrycoders.bookkaro.gateway;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * API gateway. Routes are defined in application.yml; this module adds request ids ({@link RequestIdFilter}),
 * JWT validation ({@link EdgeJwtFilter}), the rate-limit key ({@link RateLimitConfig}) and the gateway's own
 * endpoints ({@link GatewayController}). Route targets are DNS names resolved by Kubernetes or Docker.
 */
@SpringBootApplication
public class GatewayApplication {

    public static void main(String[] args) {
        SpringApplication.run(GatewayApplication.class, args);
    }
}
