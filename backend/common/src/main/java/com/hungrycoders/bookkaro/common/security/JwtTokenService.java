package com.hungrycoders.bookkaro.common.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;

/**
 * Issues and verifies HMAC-SHA256 JWTs. identity-service issues them; every service verifies locally with
 * the shared secret. Moving to RS256 with a JWKS endpoint would let services hold only the public key.
 */
@Component
public class JwtTokenService {

    private final SecretKey key;
    private final Duration ttl;
    private final Clock clock;
    private IssuedToken serviceToken;

    JwtTokenService(@Value("${bookkaro.security.jwt.secret}") String secret,
                    @Value("${bookkaro.security.jwt.ttl:PT12H}") Duration ttl,
                    Clock clock) {
        if (secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("bookkaro.security.jwt.secret must be at least 32 bytes");
        }
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.ttl = ttl;
        this.clock = clock;
    }

    public IssuedToken issue(AuthenticatedUser user) {
        Instant now = clock.instant();
        Instant expires = now.plus(ttl);
        String token = Jwts.builder()
                .subject(String.valueOf(user.id()))
                .claim("email", user.email())
                .claim("name", user.name())
                .claim("role", user.role().name())
                .issuer("bookkaro")
                .issuedAt(Date.from(now))
                .expiration(Date.from(expires))
                .signWith(key)
                .compact();
        return new IssuedToken(token, expires);
    }

    /** Short-lived token for calls to other services' /internal endpoints, cached until shortly before expiry. */
    public synchronized String serviceToken(String serviceName) {
        if (serviceToken == null || clock.instant().isAfter(serviceToken.expiresAt().minus(Duration.ofMinutes(1)))) {
            Instant now = clock.instant();
            Instant expires = now.plus(Duration.ofMinutes(10));
            serviceToken = new IssuedToken(Jwts.builder()
                    .subject("0")
                    .claim("email", serviceName + "@services.bookkaro")
                    .claim("name", serviceName)
                    .claim("role", Role.SERVICE.name())
                    .issuer("bookkaro")
                    .issuedAt(Date.from(now))
                    .expiration(Date.from(expires))
                    .signWith(key)
                    .compact(), expires);
        }
        return serviceToken.token();
    }

    /** @return the user if the token is valid; empty if expired, tampered with or malformed */
    public Optional<AuthenticatedUser> verify(String token) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(key)
                    .requireIssuer("bookkaro")
                    .clock(() -> Date.from(clock.instant()))
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            return Optional.of(new AuthenticatedUser(
                    Long.parseLong(claims.getSubject()),
                    claims.get("email", String.class),
                    claims.get("name", String.class),
                    Role.valueOf(claims.get("role", String.class))));
        } catch (JwtException | IllegalArgumentException invalid) {
            return Optional.empty();
        }
    }

    public record IssuedToken(String token, Instant expiresAt) {
    }
}
