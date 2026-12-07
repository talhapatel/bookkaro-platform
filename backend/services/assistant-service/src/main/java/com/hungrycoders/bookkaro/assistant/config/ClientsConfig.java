package com.hungrycoders.bookkaro.assistant.config;

import com.hungrycoders.bookkaro.common.client.ServiceClients;
import com.hungrycoders.bookkaro.contracts.booking.BookingClient;
import com.hungrycoders.bookkaro.contracts.catalog.CatalogClient;
import com.hungrycoders.bookkaro.contracts.payment.PaymentClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The assistant owns no movies, seats or payments. Its AI tools call the services that do:
 * catalog (search), booking (hold / cancel) and payment (pay after the customer confirmed).
 */
@Configuration
class ClientsConfig {

    @Bean
    CatalogClient catalogClient(ServiceClients clients, @Value("${bookkaro.services.catalog-url}") String url) {
        return new CatalogClient(clients.create("catalog-service", url));
    }

    @Bean
    BookingClient bookingClient(ServiceClients clients, @Value("${bookkaro.services.booking-url}") String url) {
        return new BookingClient(clients.create("booking-service", url));
    }

    @Bean
    PaymentClient paymentClient(ServiceClients clients, @Value("${bookkaro.services.payment-url}") String url) {
        return new PaymentClient(clients.create("payment-service", url));
    }
}
