package com.hungrycoders.bookkaro.identity.controller;

import com.hungrycoders.bookkaro.common.ratelimit.RateLimiter;
import com.hungrycoders.bookkaro.common.security.AuthenticatedUser;
import com.hungrycoders.bookkaro.identity.service.AuthService;
import com.hungrycoders.bookkaro.identity.entity.User;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * HTTP adapter for identity. Controllers stay thin: validate input, call a service, map to DTO.
 * Request/response records are the API contract - entities are never serialised directly.
 */
@RestController
@RequestMapping("/api/v1")
class AuthController {

    /** Brute-force protection: max 10 login attempts per minute per IP and per email. */
    private static final int LOGIN_ATTEMPTS_PER_MINUTE = 10;

    private final AuthService auth;
    private final RateLimiter rateLimiter;

    AuthController(AuthService auth, RateLimiter rateLimiter) {
        this.auth = auth;
        this.rateLimiter = rateLimiter;
    }

    @PostMapping("/auth/register")
    @ResponseStatus(HttpStatus.CREATED)
    SessionResponse register(@Valid @RequestBody RegisterRequest request) {
        return SessionResponse.from(auth.register(request.name(), request.email(), request.phone(), request.password()));
    }

    @PostMapping("/auth/login")
    SessionResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
        rateLimiter.check("login-ip:" + http.getRemoteAddr(), LOGIN_ATTEMPTS_PER_MINUTE);
        rateLimiter.check("login-email:" + request.email().toLowerCase(), LOGIN_ATTEMPTS_PER_MINUTE);
        return SessionResponse.from(auth.login(request.email(), request.password()));
    }

    @GetMapping("/users/me")
    UserResponse me(@AuthenticationPrincipal AuthenticatedUser user) {
        return UserResponse.from(auth.profile(user.id()));
    }

    @PatchMapping("/users/me")
    UserResponse update(@AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody UpdateProfileRequest request) {
        return UserResponse.from(auth.changePreferredCity(user.id(), request.preferredCity()));
    }

    record RegisterRequest(@NotBlank @Size(max = 80) String name,
                           @NotBlank @Email @Size(max = 160) String email,
                           @Pattern(regexp = "^$|^[0-9+ -]{7,20}$", message = "is not a valid phone number") String phone,
                           @NotBlank @Size(min = 8, max = 72, message = "must be 8-72 characters") String password) {
    }

    record LoginRequest(@NotBlank @Email String email, @NotBlank String password) {
    }

    record UpdateProfileRequest(@Size(max = 60) String preferredCity) {
    }

    record UserResponse(long id, String name, String email, String phone, String role, String preferredCity) {
        static UserResponse from(User u) {
            return new UserResponse(u.getId(), u.getName(), u.getEmail(), u.getPhone(), u.getRole().name(),
                    u.getPreferredCity());
        }
    }

    record SessionResponse(String token, String expiresAt, UserResponse user) {
        static SessionResponse from(AuthService.Session session) {
            return new SessionResponse(session.token(), session.expiresAt(), UserResponse.from(session.user()));
        }
    }
}
