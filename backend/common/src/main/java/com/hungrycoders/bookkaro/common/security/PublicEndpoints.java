package com.hungrycoders.bookkaro.common.security;

import org.springframework.http.HttpMethod;

import java.util.List;

/**
 * Lets each service declare its own public (unauthenticated) endpoints as a bean, so the common library
 * doesn't need to know service URLs.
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
