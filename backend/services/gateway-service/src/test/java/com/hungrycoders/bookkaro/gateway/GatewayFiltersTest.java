package com.hungrycoders.bookkaro.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.concurrent.atomic.AtomicReference;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/** Plain unit tests: no Spring context, no network. Each filter gets a fake request and a fake "rest of the chain". */
class GatewayFiltersTest {

    private static final String SECRET = "test-secret-test-secret-test-secret-0123456789";
    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");
    private final EdgeJwtFilter jwtFilter = new EdgeJwtFilter(SECRET, Clock.fixed(NOW, ZoneOffset.UTC));
    private final RequestIdFilter requestIdFilter = new RequestIdFilter();

    /** The chain records the request it received; "passed" = the filter let the request through. */
    private final AtomicReference<ServerWebExchange> passed = new AtomicReference<>();
    private final GatewayFilterChain chain = exchange -> {
        passed.set(exchange);
        return Mono.empty();
    };

    @Test
    void requestWithoutTokenPassesThrough() {
        var exchange = exchange(MockServerHttpRequest.get("/api/v1/movies"));
        jwtFilter.filter(exchange, chain).block();
        assertThat(passed.get()).isNotNull();
    }

    @Test
    void validTokenPassesThrough() {
        var exchange = exchange(MockServerHttpRequest.get("/api/v1/bookings")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(NOW.plus(Duration.ofHours(1)), SECRET)));
        jwtFilter.filter(exchange, chain).block();
        assertThat(passed.get()).isNotNull();
    }

    @Test
    void expiredTokenIsRejectedWith401() {
        var exchange = exchange(MockServerHttpRequest.get("/api/v1/bookings")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(NOW.minus(Duration.ofMinutes(1)), SECRET)));
        jwtFilter.filter(exchange, chain).block();
        assertThat(passed.get()).isNull();
        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void tokenSignedWithAnotherKeyIsRejected() {
        var exchange = exchange(MockServerHttpRequest.get("/api/v1/bookings")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(NOW.plus(Duration.ofHours(1)),
                        "an-attacker-secret-an-attacker-secret-0123456789")));
        jwtFilter.filter(exchange, chain).block();
        assertThat(passed.get()).isNull();
        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void loginIsNeverBlockedByAnOldToken() {
        var exchange = exchange(MockServerHttpRequest.post("/api/v1/auth/login")
                .header(HttpHeaders.AUTHORIZATION, "Bearer expired-or-garbage"));
        jwtFilter.filter(exchange, chain).block();
        assertThat(passed.get()).isNotNull();
    }

    @Test
    void requestIdIsCreatedWhenMissingAndKeptWhenSent() {
        var withoutId = exchange(MockServerHttpRequest.get("/api/v1/movies"));
        requestIdFilter.filter(withoutId, chain).block();
        String created = passed.get().getRequest().getHeaders().getFirst(RequestIdFilter.HEADER);
        assertThat(created).isNotBlank();
        assertThat(withoutId.getResponse().getHeaders().getFirst(RequestIdFilter.HEADER)).isEqualTo(created);

        var withId = exchange(MockServerHttpRequest.get("/api/v1/movies").header(RequestIdFilter.HEADER, "abc-123"));
        requestIdFilter.filter(withId, chain).block();
        assertThat(passed.get().getRequest().getHeaders().getFirst(RequestIdFilter.HEADER)).isEqualTo("abc-123");
    }

    private static MockServerWebExchange exchange(MockServerHttpRequest.BaseBuilder<?> request) {
        return MockServerWebExchange.from(request.build());
    }

    private static String token(Instant expires, String secret) {
        return Jwts.builder()
                .subject("7")
                .claim("role", "USER")
                .issuer("bookkaro")
                .issuedAt(Date.from(expires.minus(Duration.ofHours(2))))
                .expiration(Date.from(expires))
                .signWith(Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8)))
                .compact();
    }
}
