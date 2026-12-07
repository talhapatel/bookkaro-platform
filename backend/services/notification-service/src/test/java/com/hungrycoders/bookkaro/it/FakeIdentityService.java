package com.hungrycoders.bookkaro.it;

import com.hungrycoders.bookkaro.contracts.identity.UserDirectory;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.context.annotation.Primary;

import java.util.Optional;

/** Stands in for identity-service: every user exists and has a predictable email address. */
@TestComponent
@Primary
class FakeIdentityService implements UserDirectory {

    @Override
    public Optional<UserSummary> findById(long userId) {
        return Optional.of(new UserSummary(userId, "User " + userId, "user" + userId + "@it.bookkaro.dev", "+91 90000 00000"));
    }
}
