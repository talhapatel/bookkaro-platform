package com.hungrycoders.bookkaro.common.security;

/** The caller, taken from the JWT claims. Inject with {@code @AuthenticationPrincipal AuthenticatedUser user}. */
public record AuthenticatedUser(long id, String email, String name, Role role) {

    public boolean isAdmin() {
        return role == Role.ADMIN;
    }
}
