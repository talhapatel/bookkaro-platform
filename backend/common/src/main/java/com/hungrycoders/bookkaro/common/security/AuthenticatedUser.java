package com.hungrycoders.bookkaro.common.security;

/**
 * Who is calling, extracted from the JWT. Controllers receive it with
 * {@code @AuthenticationPrincipal AuthenticatedUser user}.
 *
 * <p>Note: no database lookup per request - everything we need is inside the signed token.
 * That is what makes JWT a good fit for microservices: any service can verify it on its own.
 */
public record AuthenticatedUser(long id, String email, String name, Role role) {

    public boolean isAdmin() {
        return role == Role.ADMIN;
    }
}
