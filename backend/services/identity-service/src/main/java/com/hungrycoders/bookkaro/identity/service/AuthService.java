package com.hungrycoders.bookkaro.identity.service;

import com.hungrycoders.bookkaro.common.error.BookKaroException;
import com.hungrycoders.bookkaro.common.error.ErrorCode;
import com.hungrycoders.bookkaro.common.event.EventPublisher;
import com.hungrycoders.bookkaro.common.security.JwtTokenService;
import com.hungrycoders.bookkaro.common.security.Role;
import com.hungrycoders.bookkaro.contracts.identity.UserRegistered;
import com.hungrycoders.bookkaro.identity.entity.User;
import com.hungrycoders.bookkaro.identity.repository.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Registration and login use cases. */
@Service
public class AuthService {

    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final JwtTokenService tokens;
    private final EventPublisher events;

    AuthService(UserRepository users, PasswordEncoder passwords, JwtTokenService tokens, EventPublisher events) {
        this.users = users;
        this.passwords = passwords;
        this.tokens = tokens;
        this.events = events;
    }

    @Transactional
    public Session register(String name, String email, String phone, String rawPassword) {
        if (users.existsByEmail(User.normalise(email))) {
            throw BookKaroException.conflict("An account with this email already exists");
        }
        User user = users.save(new User(name.trim(), email, phone, passwords.encode(rawPassword), Role.CUSTOMER));
        events.publish(UserRegistered.of(user.getId(), user.getName(), user.getEmail()));
        return sessionFor(user);
    }

    @Transactional(readOnly = true)
    public Session login(String email, String rawPassword) {
        // Same message for "no such user" and "wrong password": don't help attackers enumerate emails.
        User user = users.findByEmail(User.normalise(email))
                .filter(u -> passwords.matches(rawPassword, u.getPasswordHash()))
                .orElseThrow(() -> new BookKaroException(ErrorCode.UNAUTHORIZED, "Invalid email or password"));
        return sessionFor(user);
    }

    @Transactional(readOnly = true)
    public User profile(long userId) {
        return users.findById(userId).orElseThrow(() -> BookKaroException.notFound("User", userId));
    }

    @Transactional
    public User changePreferredCity(long userId, String city) {
        User user = profile(userId);
        user.changePreferredCity(city);
        return user;
    }

    /** Used by the demo-data seeder to create accounts with a known password. */
    @Transactional
    public User createIfMissing(String name, String email, String phone, String rawPassword, Role role) {
        return users.findByEmail(User.normalise(email))
                .orElseGet(() -> users.save(new User(name, email, phone, passwords.encode(rawPassword), role)));
    }

    private Session sessionFor(User user) {
        var issued = tokens.issue(user.toPrincipal());
        return new Session(issued.token(), issued.expiresAt().toString(), user);
    }

    public record Session(String token, String expiresAt, User user) {
    }
}
