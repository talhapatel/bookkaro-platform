package com.hungrycoders.bookkaro.contracts.identity;

import java.util.Optional;

/**
 * Read-only user lookup (e.g. notification-service needs the email address). identity-service implements it
 * against its database (UserDirectoryService); other services use {@link IdentityClient} over HTTP.
 */
public interface UserDirectory {

    Optional<UserSummary> findById(long userId);

    record UserSummary(long id, String name, String email, String phone) {
    }
}
