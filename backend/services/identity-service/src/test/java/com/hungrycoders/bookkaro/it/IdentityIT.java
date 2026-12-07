package com.hungrycoders.bookkaro.it;

import com.hungrycoders.bookkaro.contracts.identity.UserRegistered;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** identity-service: sign-up, login, profile, and the user lookup other services use. */
class IdentityIT extends IntegrationTest {

    @Test
    void registerLoginAndReadMyProfile() throws Exception {
        String email = "new-" + UUID.randomUUID() + "@it.bookkaro.dev";
        postAs(null, "/api/v1/auth/register",
                "{\"name\":\"Asha\",\"email\":\"%s\",\"phone\":\"+91 90000 11111\",\"password\":\"Secret@123\"}".formatted(email))
                .andExpect(status().isCreated());
        // every other service learns about the new customer from this event (notification-service sends a welcome)
        assertThat(publishedEvents(UserRegistered.class)).anyMatch(json -> json.contains(email));

        String token = read(postAs(null, "/api/v1/auth/login",
                "{\"email\":\"%s\",\"password\":\"Secret@123\"}".formatted(email)).andExpect(status().isOk()), "$.token");
        // the JWT is all another service needs: it can verify it without calling us
        assertThat(jwt.verify(token)).hasValueSatisfying(user -> assertThat(user.email()).isEqualTo(email));
        getAs(token, "/api/v1/users/me").andExpect(jsonPath("$.name").value("Asha"));

        // notification-service looks the user up through the internal API (service token only)
        long id = userIdOf(token);
        getAs(token, "/internal/v1/users/" + id).andExpect(status().isForbidden());
        getAs(jwt.serviceToken("notification-service"), "/internal/v1/users/" + id)
                .andExpect(jsonPath("$.email").value(email));
    }

    @Test
    void wrongPasswordAndValidationErrors() throws Exception {
        postAs(null, "/api/v1/auth/login", "{\"email\":\"nobody@it.bookkaro.dev\",\"password\":\"wrong-password\"}")
                .andExpect(status().isUnauthorized());
        postAs(null, "/api/v1/auth/register", "{\"name\":\"\",\"email\":\"not-an-email\",\"password\":\"123\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors.email").exists())
                .andExpect(jsonPath("$.errors.password").exists());
    }

    @Test
    void loginIsRateLimitedPerClientIp() throws Exception {
        String body = "{\"email\":\"nobody-rl@it.bookkaro.dev\",\"password\":\"wrong-password\"}";
        String ip = "10.9.8." + (System.nanoTime() % 200);   // our own "client", so other tests do not count
        for (int i = 0; i < 10; i++) {
            postAs(null, "/api/v1/auth/login", body, "X-Forwarded-For", ip).andExpect(status().isUnauthorized());
        }
        boolean limited = false;
        for (int i = 0; i < 15 && !limited; i++) {
            limited = postAs(null, "/api/v1/auth/login", body, "X-Forwarded-For", ip).andReturn().getResponse().getStatus() == 429;
        }
        assertThat(limited).as("11th+ login attempt from the same IP is rate limited").isTrue();
    }
}
