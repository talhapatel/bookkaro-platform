package com.hungrycoders.bookkaro.identity.service;

import com.hungrycoders.bookkaro.identity.api.UserDirectory;
import com.hungrycoders.bookkaro.identity.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

/** In-process implementation of the module's public {@link UserDirectory} port. */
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
