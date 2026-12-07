package com.hungrycoders.bookkaro.identity.config;

import com.hungrycoders.bookkaro.common.security.PublicEndpoints;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
class IdentityPublicEndpoints implements PublicEndpoints {

    @Override
    public List<Rule> rules() {
        return List.of(Rule.post("/api/v1/auth/register"), Rule.post("/api/v1/auth/login"));
    }
}
