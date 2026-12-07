package com.hungrycoders.bookkaro.assistant.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.List;

/**
 * Type-safe configuration ("bookkaro.ai.*" in application.yml). Prefer this over many @Value strings.
 *
 * @param ragStore       auto | pgvector | keyword
 * @param embeddingModel model name, used to know when chunks must be re-embedded
 * @param timeout        max time we wait for the LLM
 * @param requestsPerMinute per-user rate limit (LLM calls cost money / GPU time)
 * @param ollamaModels   local models offered in the chat's model picker (smallest = fastest)
 * @param openaiModels   OpenAI models offered when the provider is openai
 * @param chatMode       auto | agent | guided  (auto: agent for cloud models and local 7B+, guided for small local models)
 */
@ConfigurationProperties(prefix = "bookkaro.ai")
public record AssistantProperties(String ragStore, String embeddingModel, Duration timeout, int requestsPerMinute,
                                  int maxMessageLength, int memoryMessages, double minRetrievalScore,
                                  List<String> ollamaModels, List<String> openaiModels, String chatMode) {

    public AssistantProperties {
        if (ragStore == null) ragStore = "auto";
        if (embeddingModel == null) embeddingModel = "unknown";
        if (timeout == null) timeout = Duration.ofSeconds(60);
        if (requestsPerMinute <= 0) requestsPerMinute = 12;
        if (maxMessageLength <= 0) maxMessageLength = 500;
        if (memoryMessages <= 0) memoryMessages = 12;
        if (minRetrievalScore <= 0) minRetrievalScore = 0.55;
        if (ollamaModels == null) ollamaModels = List.of("qwen2.5:0.5b", "qwen2.5:1.5b", "qwen2.5:3b", "llama3.2:3b", "qwen2.5:7b");
        if (chatMode == null || chatMode.isBlank()) chatMode = "auto";
        if (openaiModels == null) openaiModels = List.of("gpt-4o-mini", "gpt-4.1-mini", "gpt-4.1-nano");
    }
}
