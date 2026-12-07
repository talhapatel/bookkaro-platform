package com.hungrycoders.bookkaro.catalog.config;

import com.hungrycoders.bookkaro.common.security.PublicEndpoints;
import org.springframework.stereotype.Component;

import java.util.List;

/** Anyone can browse the catalog without logging in - just like BookMyShow. */
@Component
class CatalogPublicEndpoints implements PublicEndpoints {

    @Override
    public List<Rule> rules() {
        return List.of(
                Rule.get("/api/v1/cities"),
                Rule.get("/api/v1/movies"),
                Rule.get("/api/v1/movies/**"),
                Rule.get("/api/v1/venues"),
                Rule.get("/api/v1/shows/*"));
    }
}
