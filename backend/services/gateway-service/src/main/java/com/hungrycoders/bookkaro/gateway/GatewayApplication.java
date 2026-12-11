package com.hungrycoders.bookkaro.gateway;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * The API gateway: the ONE door into BookKaro. Its routing table is in application.yml (spring.cloud.gateway...).
 * The Java classes next to this one add what every real gateway adds:
 * <ul>
 *   <li>{@link RequestIdFilter} - one id per request, visible in every service's log line</li>
 *   <li>{@link EdgeJwtFilter} - a forged or expired token is refused HERE, before it reaches any service</li>
 *   <li>{@link RateLimitConfig} - 20 requests/second per visitor, counted in Redis (shared by all gateway copies)</li>
 *   <li>{@link GatewayController} - health check and the "no such API" answer</li>
 * </ul>
 * Service discovery: the routes use plain DNS names (http://booking-service:8083). Kubernetes and Docker Compose
 * both resolve them, and the Kubernetes Service spreads requests over all pods. No Eureka needed.
 */
@SpringBootApplication
public class GatewayApplication {

    public static void main(String[] args) {
        SpringApplication.run(GatewayApplication.class, args);
    }
}
