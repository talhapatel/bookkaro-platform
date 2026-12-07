package com.hungrycoders.bookkaro.it;

import org.junit.jupiter.api.Test;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Who may call what. Security rules are business rules - test them like any other. */
class SecurityIT extends IntegrationTest {

    @Test
    void catalogIsPublic() throws Exception {
        getAs(null, "/api/v1/cities").andExpect(status().isOk());
        getAs(null, "/api/v1/movies").andExpect(status().isOk());
        getAs(null, "/api/v1/offers").andExpect(status().isOk());
    }

    @Test
    void bookingNeedsASignedInUser() throws Exception {
        getAs(null, "/api/v1/bookings")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void tamperedTokenIsRejected() throws Exception {
        String token = fixtures.customerToken();
        getAs(token.substring(0, token.length() - 4) + "abcd", "/api/v1/bookings").andExpect(status().isUnauthorized());
    }

    @Test
    void customersCannotUseAdminApis() throws Exception {
        getAs(fixtures.customerToken(), "/api/v1/admin/bookings/stats")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        getAs(fixtures.adminToken(), "/api/v1/admin/bookings/stats").andExpect(status().isOk());
    }

    @Test
    void validationErrorsListTheFields() throws Exception {
        postAs(null, "/api/v1/auth/register", "{\"name\":\"\",\"email\":\"not-an-email\",\"password\":\"123\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors.email").exists())
                .andExpect(jsonPath("$.errors.password").exists());
    }

    @Test
    void loginIsRateLimited() throws Exception {
        String body = "{\"email\":\"nobody-rl@it.bookkaro.dev\",\"password\":\"wrong-password\"}";
        for (int i = 0; i < 10; i++) postAs(null, "/api/v1/auth/login", body).andExpect(status().isUnauthorized());
        // (loop instead of a single call: robust even if the test runs exactly across a minute boundary)
        boolean limited = false;
        for (int i = 0; i < 15 && !limited; i++) {
            limited = postAs(null, "/api/v1/auth/login", body).andReturn().getResponse().getStatus() == 429;
        }
        org.assertj.core.api.Assertions.assertThat(limited).as("11th+ login attempt is rate limited").isTrue();
    }
}
