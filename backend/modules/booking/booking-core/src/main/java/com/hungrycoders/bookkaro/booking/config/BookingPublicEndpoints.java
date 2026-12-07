package com.hungrycoders.bookkaro.booking.config;

import com.hungrycoders.bookkaro.common.security.PublicEndpoints;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
class BookingPublicEndpoints implements PublicEndpoints {

    @Override
    public List<Rule> rules() {
        return List.of(
                Rule.get("/api/v1/shows/*/seat-map"),
                Rule.post("/api/v1/bookings/price-preview"),
                Rule.get("/api/v1/offers"));
    }
}
