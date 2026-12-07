package com.hungrycoders.bookkaro.common.security;

import org.springframework.http.HttpMethod;

import java.util.List;

/**
 * Each service declares which of ITS endpoints are public (no login needed).
 *
 * <p>Why not one big list in SecurityConfig? Because then the common library would need to know every
 * service's URLs (tight coupling). With this interface a service just adds a bean.
 * Pattern: <b>Open/Closed principle</b> - open for extension, closed for modification.
 */
public interface PublicEndpoints {

    List<Rule> rules();

    record Rule(HttpMethod method, String pattern) {
        public static Rule get(String pattern) {
            return new Rule(HttpMethod.GET, pattern);
        }

        public static Rule post(String pattern) {
            return new Rule(HttpMethod.POST, pattern);
        }

        public static Rule any(String pattern) {
            return new Rule(null, pattern);
        }
    }
}
