package com.hungrycoders.bookkaro.assistant.config;

import com.hungrycoders.bookkaro.assistant.repository.JdbcChatMemoryRepository;
import com.hungrycoders.bookkaro.assistant.rag.PgVectorKnowledgeBase;
import com.hungrycoders.bookkaro.assistant.rag.PolicyDocumentService;
import com.hungrycoders.bookkaro.assistant.rag.UpgradingKnowledgeBase;
import com.hungrycoders.bookkaro.common.security.PublicEndpoints;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.List;

/** Wires the Gen AI building blocks. Every piece degrades gracefully when no model is configured. */
@Configuration
@EnableConfigurationProperties(AssistantProperties.class)
class AssistantConfig {

    private static final Logger log = LoggerFactory.getLogger(AssistantConfig.class);

    /**
     * Picks the RAG strategy: embeddings in pgvector when an embedding model is configured, otherwise keyword
     * search (<b>Strategy</b> chosen by a small <b>Factory</b> method). The documents come from
     * {@link PolicyDocumentService} (built-in + uploaded by an admin).
     */
    @Bean
    UpgradingKnowledgeBase policyKnowledgeBase(PolicyDocumentService documents, ObjectProvider<EmbeddingModel> embeddingModel,
                                               JdbcClient db, AssistantProperties props) {
        EmbeddingModel model = embeddingModel.getIfAvailable();
        if ("keyword".equals(props.ragStore()) || model == null) {
            log.info("RAG strategy: keyword TF-IDF");
            return new UpgradingKnowledgeBase(documents::allChunks, null, 60);
        }
        // Start with keywords, switch to pgvector once the embedding model answers.
        return new UpgradingKnowledgeBase(documents::allChunks,
                () -> new PgVectorKnowledgeBase(db, model, props.embeddingModel(), props.minRetrievalScore()), 60);
    }

    /**
     * Short-term conversation memory: the last N messages per conversation, stored in Postgres so it
     * survives restarts and works across several app instances.
     */
    @Bean
    ChatMemory chatMemory(AssistantProperties props, JdbcClient db) {
        return MessageWindowChatMemory.builder()
                .chatMemoryRepository(new JdbcChatMemoryRepository(db))
                .maxMessages(props.memoryMessages())
                .build();
    }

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
