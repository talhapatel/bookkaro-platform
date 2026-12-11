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
 * AUTHENTICATION AT THE EDGE: if a request carries "Authorization: Bearer &lt;jwt&gt;", the gateway checks the
 * signature, the issuer and the expiry. A forged or expired token gets 401 here and never reaches a service.
 *
 * <p>What the gateway does NOT do: decide who may do what (AUTHORIZATION). "Can user 7 cancel booking 42?" needs
 * the booking's data, so each service still checks the token and the rules itself. Gateway = "is this a real
 * ticket?", service = "does this ticket open THIS door?". Checking twice is cheap and means a service is never
 * exposed just because someone found a way around the gateway (zero trust).
 *
 * <p>Requests WITHOUT a token pass through: browsing movies is public, and each service knows which of its
 * endpoints need a login. Login itself (/api/v1/auth/**) is never checked here, so an old token left in the
 * browser cannot block signing in again.
 */
@Component
class EdgeJwtFilter implements GlobalFilter, Ordered {

    private static final String BEARER = "Bearer ";
    private final JwtParser parser;

    EdgeJwtFilter(@Value("${bookkaro.security.jwt.secret}") String secret, Clock clock) {
        SecretKey key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));   // same secret as the services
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
        return Ordered.HIGHEST_PRECEDENCE + 10;   // right after the request id, before routing
    }
}
