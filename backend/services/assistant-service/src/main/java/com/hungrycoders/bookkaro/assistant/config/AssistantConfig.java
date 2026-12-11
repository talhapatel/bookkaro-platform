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

/** Assistant beans. Each one falls back to a working default when no model is configured. */
@Configuration
@EnableConfigurationProperties(AssistantProperties.class)
class AssistantConfig {

    private static final Logger log = LoggerFactory.getLogger(AssistantConfig.class);

    /**
     * Policy search: pgvector when an embedding model is configured, keyword search otherwise. Documents come
     * from {@link PolicyDocumentService} (built-in plus admin uploads).
     */
    @Bean
    UpgradingKnowledgeBase policyKnowledgeBase(PolicyDocumentService documents, ObjectProvider<EmbeddingModel> embeddingModel,
                                               JdbcClient db, AssistantProperties props) {
        EmbeddingModel model = embeddingModel.getIfAvailable();
        if ("keyword".equals(props.ragStore()) || model == null) {
            log.info("RAG strategy: keyword TF-IDF");
            return new UpgradingKnowledgeBase(documents::allChunks, null, 60);
        }
        // keyword search until the embedding model responds, then pgvector
        return new UpgradingKnowledgeBase(documents::allChunks,
                () -> new PgVectorKnowledgeBase(db, model, props.embeddingModel(), props.minRetrievalScore()), 60);
    }

    /** Chat memory: the last N messages per conversation, stored in Postgres. */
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
