package com.hungrycoders.bookkaro.identity.service;

import com.hungrycoders.bookkaro.contracts.identity.UserDirectory;
import com.hungrycoders.bookkaro.identity.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

/** Implements the {@link UserDirectory} contract; notification-service reaches it through InternalUserController. */
@Service
class UserDirectoryService implements UserDirectory {

    private final UserRepository users;

    UserDirectoryService(UserRepository users) {
        this.users = users;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<UserSummary> findById(long userId) {
        return users.findById(userId)
                .map(u -> new UserSummary(u.getId(), u.getName(), u.getEmail(), u.getPhone()));
    }
}
