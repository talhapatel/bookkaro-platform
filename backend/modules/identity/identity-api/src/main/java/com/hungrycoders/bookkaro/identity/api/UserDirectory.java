package com.hungrycoders.bookkaro.identity.api;

import java.util.Optional;

/**
 * Read-only lookup of users for other modules (e.g. notification needs an email address).
 *
 * <p>Monolith: implemented in-process by identity-core.
 * Microservices: implemented by an HTTP client calling identity-service (same interface, no caller changes).
 */
public interface UserDirectory {

    Optional<UserSummary> findById(long userId);

    record UserSummary(long id, String name, String email, String phone) {
    }
}
