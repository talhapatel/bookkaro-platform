package com.hungrycoders.bookkaro.contracts.identity;

import com.hungrycoders.bookkaro.common.client.ServiceClient;

import java.util.Optional;

/** HTTP client for identity-service's internal API. Used by notification-service to find an email address. */
public class IdentityClient implements UserDirectory {

    private final ServiceClient http;

    public IdentityClient(ServiceClient http) {
        this.http = http;
    }

    @Override
    public Optional<UserSummary> findById(long userId) {
        return http.find(UserSummary.class, "/internal/v1/users/{id}", userId);
    }
}
