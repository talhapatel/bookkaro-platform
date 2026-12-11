package com.hungrycoders.bookkaro.gateway;

import java.net.InetSocketAddress;
import java.time.Clock;

import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.cloud.gateway.support.ipresolver.XForwardedRemoteAddressResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import reactor.core.publisher.Mono;

/**
 * Who is "one visitor" for the rate limiter (RequestRateLimiter in application.yml: 20 requests/second, bursts of 40)?
 *
 * <p>On the server every request arrives from Traefik, so the TCP address is always Traefik's. Traefik writes the
 * real visitor's IP into X-Forwarded-For. maxTrustedIndex(1) = "trust exactly ONE proxy in front of us": take the
 * address that proxy added, and ignore anything a client typed into the header itself (spoofing).
 * Locally (Docker Compose) there is no proxy and no header: the TCP address is used.
 *
 * <p>The counters live in Redis, so two gateway copies share one limit per visitor - unlike nginx's in-memory
 * counter, which each copy keeps on its own.
 */
@Configuration(proxyBeanMethods = false)
class RateLimitConfig {

    @Bean
    KeyResolver clientIpKeyResolver() {
        XForwardedRemoteAddressResolver resolver = XForwardedRemoteAddressResolver.maxTrustedIndex(1);
        return exchange -> {
            InetSocketAddress address = resolver.resolve(exchange);
            return Mono.just(address == null ? "unknown" : address.getHostString());
        };
    }

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
