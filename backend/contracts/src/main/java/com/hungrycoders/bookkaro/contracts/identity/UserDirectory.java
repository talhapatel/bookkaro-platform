package com.hungrycoders.bookkaro.contracts.identity;

import java.util.Optional;

/**
 * Read-only lookup of users for other services (notification-service needs an email address).
 *
 * <p>Two implementations of ONE interface: identity-service implements it with its database (UserDirectoryService),
 * everybody else gets {@link IdentityClient}, which calls identity-service over HTTP. Callers cannot tell the difference.
 */
public interface UserDirectory {

    Optional<UserSummary> findById(long userId);

    record UserSummary(long id, String name, String email, String phone) {
    }
}
