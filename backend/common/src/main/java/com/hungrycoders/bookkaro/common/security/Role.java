package com.hungrycoders.bookkaro.common.security;

/**
 * CUSTOMER and ADMIN are people. SERVICE is another BookKaro microservice calling an /internal endpoint
 * (service-to-service call, see {@link JwtTokenService#serviceToken(String)}).
 */
public enum Role {
    CUSTOMER,
    ADMIN,
    DEMO_ADMIN,
    SERVICE
}
