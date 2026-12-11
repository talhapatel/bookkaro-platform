package com.hungrycoders.bookkaro.assistant.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.List;

/**
 * Settings under {@code bookkaro.ai}.
 *
 * @param timeout           LLM call timeout
 * @param requestsPerMinute per-user rate limit
 * @param ollamaModels      local models shown in the model picker
 * @param openaiModels      OpenAI models shown when the provider is openai
 */
@ConfigurationProperties(prefix = "bookkaro.ai")
public record AssistantProperties(Duration timeout, int requestsPerMinute, int maxMessageLength, int memoryMessages,
                                  List<String> ollamaModels, List<String> openaiModels) {

    public AssistantProperties {
        if (timeout == null) timeout = Duration.ofSeconds(60);
        if (requestsPerMinute <= 0) requestsPerMinute = 12;
        if (maxMessageLength <= 0) maxMessageLength = 500;
        if (memoryMessages <= 0) memoryMessages = 12;
        if (ollamaModels == null) ollamaModels = List.of("qwen2.5:0.5b", "qwen2.5:1.5b", "qwen2.5:3b", "llama3.2:3b", "qwen2.5:7b");
        if (openaiModels == null) openaiModels = List.of("gpt-4o-mini", "gpt-4.1-mini", "gpt-4.1-nano");
    }
}
