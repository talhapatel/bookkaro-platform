package com.hungrycoders.bookkaro.gateway;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Gateway settings from application.yml ({@code bookkaro.gateway.*}). */
@ConfigurationProperties("bookkaro.gateway")
record GatewayProperties(List<String> publicEndpoints) {

    GatewayProperties {
        publicEndpoints = publicEndpoints == null ? List.of() : List.copyOf(publicEndpoints);
    }
}
