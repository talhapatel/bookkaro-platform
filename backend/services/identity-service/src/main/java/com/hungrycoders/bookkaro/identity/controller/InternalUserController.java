package com.hungrycoders.bookkaro.identity.controller;

import com.hungrycoders.bookkaro.common.error.BookKaroException;
import com.hungrycoders.bookkaro.contracts.identity.UserDirectory;
import com.hungrycoders.bookkaro.contracts.identity.UserDirectory.UserSummary;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** INTERNAL API: notification-service looks up where to send a message (server side of {@code IdentityClient}). */
@RestController
@RequestMapping("/internal/v1/users")
class InternalUserController {

    private final UserDirectory users;

    InternalUserController(UserDirectory users) {
        this.users = users;
    }

    @GetMapping("/{id}")
    UserSummary user(@PathVariable long id) {
        return users.findById(id).orElseThrow(() -> BookKaroException.notFound("User", id));
    }
}
