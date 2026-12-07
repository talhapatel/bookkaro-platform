package com.hungrycoders.bookkaro.common.security;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class JwtTokenServiceTest {

    private static final String SECRET = "a-test-secret-that-is-long-enough-for-hs256!";
    private final AuthenticatedUser user = new AuthenticatedUser(7, "a@b.dev", "Asha", Role.CUSTOMER);

    @Test
    void roundTripsTheUser() {
        var tokens = new JwtTokenService(SECRET, Duration.ofHours(1), Clock.systemUTC());

        assertThat(tokens.verify(tokens.issue(user).token())).contains(user);
    }

    @Test
    void rejectsTamperedTokens() {
        var tokens = new JwtTokenService(SECRET, Duration.ofHours(1), Clock.systemUTC());
        String token = tokens.issue(user).token();
        String tampered = token.substring(0, token.length() - 3) + "abc";

        assertThat(tokens.verify(tampered)).isEmpty();
    }

    @Test
    void rejectsExpiredTokens() {
        Instant issuedAt = Instant.parse("2026-01-01T10:00:00Z");
        var issuer = new JwtTokenService(SECRET, Duration.ofMinutes(5), Clock.fixed(issuedAt, ZoneOffset.UTC));
        var later = new JwtTokenService(SECRET, Duration.ofMinutes(5),
                Clock.fixed(issuedAt.plus(Duration.ofMinutes(10)), ZoneOffset.UTC));

        assertThat(later.verify(issuer.issue(user).token())).isEmpty();
    }
}
