package com.hungrycoders.bookkaro.it;

import com.hungrycoders.bookkaro.common.security.Role;
import org.junit.jupiter.api.Test;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Who may call what in booking-service: public, customer, admin and the service-only /internal API. */
class BookingSecurityIT extends IntegrationTest {

    @Test
    void offersArePublicBookingsNeedASignedInUser() throws Exception {
        getAs(null, "/api/v1/offers").andExpect(status().isOk());
        getAs(null, "/api/v1/bookings").andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        String token = customerToken();
        getAs(token.substring(0, token.length() - 4) + "abcd", "/api/v1/bookings").andExpect(status().isUnauthorized());
    }

    @Test
    void onlyAdminsSeeTheDashboard() throws Exception {
        getAs(customerToken(), "/api/v1/admin/bookings/stats").andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        getAs(adminToken(), "/api/v1/admin/bookings/stats").andExpect(status().isOk());
    }

    @Test
    void internalApiIsOnlyForOtherServices() throws Exception {
        String url = "/internal/v1/bookings/recent?userId=1";
        getAs(null, url).andExpect(status().isUnauthorized());
        getAs(customerToken(), url).andExpect(status().isForbidden());
        getAs(adminToken(), url).andExpect(status().isForbidden());
        getAs(jwt.serviceToken("payment-service"), url).andExpect(status().isOk());
    }
}
