package com.hungrycoders.bookkaro.payment.config;

import com.hungrycoders.bookkaro.common.client.ServiceClients;
import com.hungrycoders.bookkaro.contracts.booking.BookingClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The services payment-service CALLS (synchronous HTTP). Just one: booking-service, to ask
 * "how much is booking 42, and is it still waiting for payment?" right before charging the customer.
 * Everything else between payment and booking goes through Kafka events.
 */
@Configuration
class ClientsConfig {

    @Bean
    BookingClient bookingClient(ServiceClients clients, @Value("${bookkaro.services.booking-url}") String url) {
        return new BookingClient(clients.create("booking-service", url));
    }
}
