package com.hungrycoders.bookkaro.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicReference;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * Plain unit tests: no Spring context, no network. Each filter gets a fake request and a fake "rest of the chain".
 * The auth filter uses the REAL public list from application.yml.
 */
class GatewayFiltersTest {

    private static final String SECRET = "test-secret-test-secret-test-secret-0123456789";
    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");

    private final EdgeAuthFilter authFilter =
            new EdgeAuthFilter(SECRET, Clock.fixed(NOW, ZoneOffset.UTC), new GatewayProperties(publicListFromYaml()));
    private final RequestIdFilter requestIdFilter = new RequestIdFilter();

    /** The chain records the request it received; "passed" = the filter let the request through. */
    private final AtomicReference<ServerWebExchange> passed = new AtomicReference<>();
    private final GatewayFilterChain chain = exchange -> {
        passed.set(exchange);
        return Mono.empty();
    };

    // ---- public pages: no login needed ----

    @Test
    void publicApiWorksWithoutToken() {
        assertPasses(MockServerHttpRequest.get("/api/v1/movies"));
        assertPasses(MockServerHttpRequest.get("/api/v1/movies/5/showtimes"));
        assertPasses(MockServerHttpRequest.get("/api/v1/seat-maps/12"));
        assertPasses(MockServerHttpRequest.post("/api/v1/webhooks/razorpay"));
        assertPasses(MockServerHttpRequest.post("/api/v1/mcp"));
    }

    @Test
    void websiteAndHealthAreNotChecked() {
        assertPasses(MockServerHttpRequest.get("/"));
        assertPasses(MockServerHttpRequest.get("/gateway/health"));
    }

    @Test
    void loginIsNeverBlockedByAnOldToken() {
        assertPasses(MockServerHttpRequest.post("/api/v1/auth/login")
                .header(HttpHeaders.AUTHORIZATION, "Bearer expired-or-garbage"));
    }

    // ---- login required ----

    @Test
    void protectedApiWithoutTokenGets401() {
        assertRejected(MockServerHttpRequest.get("/api/v1/bookings"), HttpStatus.UNAUTHORIZED);
        assertRejected(MockServerHttpRequest.post("/api/v1/payments"), HttpStatus.UNAUTHORIZED);
        assertRejected(MockServerHttpRequest.post("/api/v1/assistant/chat"), HttpStatus.UNAUTHORIZED);
    }

    @Test
    void publicPathWithWrongMethodStillNeedsLogin() {
        // GET /movies is public, but changing a movie is not
        assertRejected(MockServerHttpRequest.post("/api/v1/movies"), HttpStatus.UNAUTHORIZED);
    }

    @Test
    void validTokenPassesThrough() {
        assertPasses(MockServerHttpRequest.get("/api/v1/bookings").header(HttpHeaders.AUTHORIZATION, bearer("USER")));
    }

    @Test
    void expiredTokenIsRejectedWith401() {
        assertRejected(MockServerHttpRequest.get("/api/v1/bookings").header(HttpHeaders.AUTHORIZATION,
                "Bearer " + token("USER", NOW.minus(Duration.ofMinutes(1)), SECRET)), HttpStatus.UNAUTHORIZED);
    }

    @Test
    void tokenSignedWithAnotherKeyIsRejected() {
        assertRejected(MockServerHttpRequest.get("/api/v1/bookings").header(HttpHeaders.AUTHORIZATION,
                "Bearer " + token("USER", NOW.plus(Duration.ofHours(1)), "an-attacker-secret-an-attacker-secret-0123456789")),
                HttpStatus.UNAUTHORIZED);
    }

    @Test
    void badTokenIsRejectedEvenOnPublicPages() {
        assertRejected(MockServerHttpRequest.get("/api/v1/movies").header(HttpHeaders.AUTHORIZATION, "Bearer garbage"),
                HttpStatus.UNAUTHORIZED);
    }

    // ---- admin only ----

    @Test
    void adminPagesNeedAdminRole() {
        assertRejected(MockServerHttpRequest.get("/api/v1/admin/bookings/stats"), HttpStatus.UNAUTHORIZED);
        assertRejected(MockServerHttpRequest.get("/api/v1/admin/bookings/stats")
                .header(HttpHeaders.AUTHORIZATION, bearer("USER")), HttpStatus.FORBIDDEN);
        assertPasses(MockServerHttpRequest.get("/api/v1/admin/bookings/stats")
                .header(HttpHeaders.AUTHORIZATION, bearer("ADMIN")));
    }

    @Test
    void demoAdminHasOnlyReadAccessToCuratedViews() {
        assertPasses(MockServerHttpRequest.get("/api/v1/admin/catalog/shows")
                .header(HttpHeaders.AUTHORIZATION, bearer("DEMO_ADMIN")));
        assertRejected(MockServerHttpRequest.get("/api/v1/admin/ai/documents")
                .header(HttpHeaders.AUTHORIZATION, bearer("DEMO_ADMIN")), HttpStatus.FORBIDDEN);
        assertRejected(MockServerHttpRequest.post("/api/v1/mcp")
                .header(HttpHeaders.AUTHORIZATION, bearer("DEMO_ADMIN")), HttpStatus.FORBIDDEN);
    }

    // ---- request id ----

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

    // ---- helpers ----

    private void assertPasses(MockServerHttpRequest.BaseBuilder<?> request) {
        passed.set(null);
        authFilter.filter(exchange(request), chain).block();
        assertThat(passed.get()).as("request should pass").isNotNull();
    }

    private void assertRejected(MockServerHttpRequest.BaseBuilder<?> request, HttpStatus status) {
        passed.set(null);
        var exchange = exchange(request);
        authFilter.filter(exchange, chain).block();
        assertThat(passed.get()).as("request should be stopped").isNull();
        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(status);
    }

    private static MockServerWebExchange exchange(MockServerHttpRequest.BaseBuilder<?> request) {
        return MockServerWebExchange.from(request.build());
    }

    private static String bearer(String role) {
        return "Bearer " + token(role, NOW.plus(Duration.ofHours(1)), SECRET);
    }

    private static String token(String role, Instant expires, String secret) {
        return Jwts.builder()
                .subject("7")
                .claim("role", role)
                .issuer("bookkaro")
                .issuedAt(Date.from(expires.minus(Duration.ofHours(2))))
                .expiration(Date.from(expires))
                .signWith(Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8)))
                .compact();
    }

    private static List<String> publicListFromYaml() {
        var yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource("application.yml"));
        Properties properties = yaml.getObject();
        List<String> list = new ArrayList<>();
        for (int i = 0; properties.containsKey("bookkaro.gateway.public-endpoints[" + i + "]"); i++) {
            list.add(properties.getProperty("bookkaro.gateway.public-endpoints[" + i + "]"));
        }
        assertThat(list).isNotEmpty();
        return list;
    }
}
