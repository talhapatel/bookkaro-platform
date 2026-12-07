package com.hungrycoders.bookkaro.notification.config;

import com.hungrycoders.bookkaro.common.client.ServiceClients;
import com.hungrycoders.bookkaro.contracts.identity.IdentityClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** notification-service calls identity-service to find a customer's email and phone number. */
@Configuration
class ClientsConfig {

    @Bean
    IdentityClient identityClient(ServiceClients clients, @Value("${bookkaro.services.identity-url}") String url) {
        return new IdentityClient(clients.create("identity-service", url));
    }
}
