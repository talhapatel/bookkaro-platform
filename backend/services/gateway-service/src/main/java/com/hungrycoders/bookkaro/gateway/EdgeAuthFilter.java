package com.hungrycoders.bookkaro.gateway;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Date;
import java.util.List;

import javax.crypto.SecretKey;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;
import reactor.core.publisher.Mono;

/**
 * The security guard at the door: checks WHO you are before a request reaches a service.
 *
 * <ol>
 *   <li>Not an API call (website, Swagger, /gateway/health)? Let it through.</li>
 *   <li>Login or register? Let it through, even with an old token in the browser.</li>
 *   <li>A token was sent? It must be ours and not expired, otherwise 401.</li>
 *   <li>A public API call (movie list, seat map, ...)? Let it through.</li>
 *   <li>No token? 401 "please sign in".</li>
 *   <li>An admin URL and the user is not ADMIN? 403.</li>
 * </ol>
 *
 * <p>The services still check the token again and decide WHAT you may do (e.g. only the owner can cancel a
 * booking). The public list is in application.yml ({@code bookkaro.gateway.public-endpoints}).
 */
@Component
class EdgeAuthFilter implements GlobalFilter, Ordered {

    private static final String BEARER = "Bearer ";

    private final JwtParser parser;
    private final List<PublicEndpoint> publicEndpoints;

    EdgeAuthFilter(@Value("${bookkaro.security.jwt.secret}") String secret, Clock clock, GatewayProperties properties) {
        SecretKey key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.parser = Jwts.parser()
                .verifyWith(key)
                .requireIssuer("bookkaro")
                .clock(() -> Date.from(clock.instant()))
                .build();
        this.publicEndpoints = properties.publicEndpoints().stream().map(PublicEndpoint::parse).toList();
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        String path = request.getPath().value();

        // 1 + 2: only API calls are checked; login and register are always open
        if (!path.startsWith("/api/") || path.startsWith("/api/v1/auth/")) {
            return chain.filter(exchange);
        }

        // 3: a token that was sent must be valid
        Claims user = null;
        String token = bearerToken(request);
        if (token != null) {
            try {
                user = parser.parseSignedClaims(token).getPayload();
            } catch (JwtException | IllegalArgumentException invalid) {
                return reject(exchange, HttpStatus.UNAUTHORIZED, "INVALID_TOKEN",
                        "The login token is invalid or expired. Please log in again.");
            }
        }

        // The public demo login may read the same public catalog and two curated admin views.
        if (user != null && "DEMO_ADMIN".equals(user.get("role", String.class))) {
            if (HttpMethod.GET.equals(request.getMethod()) &&
                    (isPublic(request) || path.equals("/api/v1/users/me")
                            || path.equals("/api/v1/admin/catalog/shows") || path.equals("/api/v1/admin/ai/rag"))) {
                return chain.filter(exchange);
            }
            return reject(exchange, HttpStatus.FORBIDDEN, "FORBIDDEN", "The admin demo account is read-only");
        }

        // 4: public API calls need no login
        if (isPublic(request)) {
            return chain.filter(exchange);
        }

        // 5: everything else needs a login
        if (user == null) {
            return reject(exchange, HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Please sign in to continue");
        }

        // 6: admin pages need the ADMIN role
        if (path.startsWith("/api/v1/admin/") && !"ADMIN".equals(user.get("role", String.class))) {
            return reject(exchange, HttpStatus.FORBIDDEN, "FORBIDDEN", "You are not allowed to do this");
        }

        return chain.filter(exchange);
    }

    private boolean isPublic(ServerHttpRequest request) {
        return publicEndpoints.stream().anyMatch(endpoint -> endpoint.matches(request));
    }

    private static String bearerToken(ServerHttpRequest request) {
        String header = request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        return header != null && header.startsWith(BEARER) ? header.substring(BEARER.length()) : null;
    }

    private static Mono<Void> reject(ServerWebExchange exchange, HttpStatus status, String code, String detail) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.APPLICATION_PROBLEM_JSON);
        String body = """
                {"title":"%s","status":%d,"detail":"%s","code":"%s"}"""
                .formatted(status.getReasonPhrase(), status.value(), detail, code);
        return response.writeWith(Mono.just(response.bufferFactory().wrap(body.getBytes(StandardCharsets.UTF_8))));
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 10;   // after RequestIdFilter, before routing
    }

    /** One line of the public list, e.g. "GET /api/v1/movies/**" or "ANY /api/v1/mcp/**". */
    record PublicEndpoint(HttpMethod method, PathPattern pattern) {

        static PublicEndpoint parse(String line) {
            String[] parts = line.trim().split("\\s+");
            if (parts.length != 2) {
                throw new IllegalArgumentException("Expected 'METHOD /path', got: " + line);
            }
            HttpMethod method = "ANY".equalsIgnoreCase(parts[0]) ? null : HttpMethod.valueOf(parts[0].toUpperCase());
            return new PublicEndpoint(method, PathPatternParser.defaultInstance.parse(parts[1]));
        }

        boolean matches(ServerHttpRequest request) {
            return (method == null || method.equals(request.getMethod()))
                    && pattern.matches(request.getPath().pathWithinApplication());
        }
    }
}
