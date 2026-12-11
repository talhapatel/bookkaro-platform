package com.hungrycoders.bookkaro.assistant.config;

import com.hungrycoders.bookkaro.assistant.repository.JpaChatMemoryRepository;
import com.hungrycoders.bookkaro.common.security.PublicEndpoints;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
@EnableConfigurationProperties(AssistantProperties.class)
class AssistantConfig {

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
