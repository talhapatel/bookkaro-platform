package com.hungrycoders.bookkaro.assistant.config;

import com.hungrycoders.bookkaro.assistant.repository.JpaChatMemoryRepository;
import com.hungrycoders.bookkaro.common.client.ServiceClients;
import com.hungrycoders.bookkaro.common.security.PublicEndpoints;
import com.hungrycoders.bookkaro.contracts.booking.BookingClient;
import com.hungrycoders.bookkaro.contracts.catalog.CatalogClient;
import com.hungrycoders.bookkaro.contracts.payment.PaymentClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
@EnableConfigurationProperties(AssistantProperties.class)
class AssistantConfig {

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

    /** Chat memory: the last N messages of each conversation, saved in Postgres. */
    @Bean
    ChatMemory chatMemory(JpaChatMemoryRepository repository, AssistantProperties props) {
        return MessageWindowChatMemory.builder()
                .chatMemoryRepository(repository)
                .maxMessages(props.memoryMessages())
                .build();
    }

    /** Endpoints that work without logging in. */
    @Bean
    PublicEndpoints assistantPublicEndpoints() {
        return () -> List.of(
                PublicEndpoints.Rule.get("/api/v1/assistant/status"),
                PublicEndpoints.Rule.get("/api/v1/assistant/models"),
                PublicEndpoints.Rule.post("/api/v1/assistant/smart-search"),
                PublicEndpoints.Rule.any("/api/v1/mcp"),
                PublicEndpoints.Rule.any("/api/v1/mcp/**"));
    }
}
