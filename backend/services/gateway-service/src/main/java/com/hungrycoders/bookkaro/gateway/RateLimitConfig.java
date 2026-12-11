package com.hungrycoders.bookkaro.gateway;

import java.net.InetSocketAddress;
import java.time.Clock;

import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.cloud.gateway.support.ipresolver.XForwardedRemoteAddressResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import reactor.core.publisher.Mono;

/**
 * Rate-limit key: the client IP. Behind Traefik the TCP peer is the proxy, so the address it appended to
 * X-Forwarded-For is used (maxTrustedIndex(1) ignores client-supplied values). Counters live in Redis and are
 * shared across gateway replicas.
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
