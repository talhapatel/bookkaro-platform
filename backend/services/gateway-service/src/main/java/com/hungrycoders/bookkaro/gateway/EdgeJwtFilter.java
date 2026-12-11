package com.hungrycoders.bookkaro.gateway;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Date;

import javax.crypto.SecretKey;

import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * Validates bearer tokens (signature, issuer, expiry) at the edge and rejects invalid ones with 401.
 *
 * <p>Authorization stays in the services, which re-validate the token and apply resource-level rules.
 * Requests without a token are forwarded unchanged, since each service decides which endpoints are public.
 * /api/v1/auth/** is skipped so a stale token cannot block login.
 */
@Component
class EdgeJwtFilter implements GlobalFilter, Ordered {

    private static final String BEARER = "Bearer ";
    private final JwtParser parser;

    EdgeJwtFilter(@Value("${bookkaro.security.jwt.secret}") String secret, Clock clock) {
        SecretKey key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.parser = Jwts.parser()
                .verifyWith(key)
                .requireIssuer("bookkaro")
                .clock(() -> Date.from(clock.instant()))
                .build();
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String path = exchange.getRequest().getPath().value();
        String header = exchange.getRequest().getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.startsWith(BEARER) || path.startsWith("/api/v1/auth/")) {
            return chain.filter(exchange);
        }
        try {
            parser.parseSignedClaims(header.substring(BEARER.length()));
            return chain.filter(exchange);
        } catch (JwtException | IllegalArgumentException invalid) {
            return unauthorized(exchange.getResponse());
        }
    }

    private static Mono<Void> unauthorized(ServerHttpResponse response) {
        response.setStatusCode(HttpStatus.UNAUTHORIZED);
        response.getHeaders().setContentType(MediaType.APPLICATION_PROBLEM_JSON);
        byte[] body = """
                {"title":"Unauthorized","status":401,"detail":"The login token is invalid or expired. Please log in again.","code":"INVALID_TOKEN"}"""
                .getBytes(StandardCharsets.UTF_8);
        DataBuffer buffer = response.bufferFactory().wrap(body);
        return response.writeWith(Mono.just(buffer));
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 10;   // after RequestIdFilter, before routing
    }
}
