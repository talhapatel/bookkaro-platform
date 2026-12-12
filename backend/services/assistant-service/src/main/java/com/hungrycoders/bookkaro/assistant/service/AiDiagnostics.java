package com.hungrycoders.bookkaro.assistant.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.env.Environment;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;

/**
 * Checks every 30 s whether the configured model is available (for Ollama: downloaded) and warms it up once
 * so the first user request does not pay the model load time. Exposed via GET /api/v1/assistant/status.
 */
@Component
public class AiDiagnostics {

    private static final Logger log = LoggerFactory.getLogger(AiDiagnostics.class);

    private final ChatModel chatModel;           // null when AI is off
    private final String provider;
    private final String model;
    private final String ollamaUrl;
    private final boolean openAiKeySet;
    private final Clock clock;
    private final AiModelService models;

    private volatile Boolean modelReady;         // null until checked
    private volatile boolean warmedUp;
    private volatile String lastError;
    private volatile Instant lastErrorAt;

    AiDiagnostics(ObjectProvider<ChatModel> chatModel, Environment env, Clock clock, AiModelService models) {
        this.models = models;
        this.chatModel = chatModel.getIfAvailable();
        this.provider = this.chatModel == null ? "none" : env.getProperty("spring.ai.model.chat", "unknown");
        this.model = switch (provider) {
            case "ollama" -> env.getProperty("spring.ai.ollama.chat.options.model", "?");
            case "openai" -> env.getProperty("spring.ai.openai.chat.model", "?");
            default -> "-";
        };
        this.ollamaUrl = env.getProperty("spring.ai.ollama.base-url", "http://localhost:11434");
        this.openAiKeySet = !env.getProperty("spring.ai.openai.api-key", "not-set").equals("not-set");
        this.clock = clock;
    }

    @Scheduled(initialDelay = 3_000, fixedDelay = 30_000)
    void checkModel() {
        if (chatModel == null) return;
        modelReady = switch (provider) {
            case "ollama" -> models.isInstalled(model);
            case "openai" -> openAiKeySet;
            default -> true;
        };
        if (Boolean.TRUE.equals(modelReady) && !warmedUp) {
            warmedUp = true;
            Thread.ofVirtual().name("llm-warmup").start(this::warmUp);
        }
    }

    private void warmUp() {
        try {
            long start = System.nanoTime();
            // Probe the chat model with a fixed message. This call has no user history or tools.
            chatModel.call("Reply with the single word OK.");
            log.info("LLM {} warmed up in {} ms", model, (System.nanoTime() - start) / 1_000_000);
        } catch (RuntimeException e) {
            warmedUp = false; // retried on the next check
            recordFailure(e);
        }
    }

    void recordFailure(Throwable failure) {
        lastError = failure.getClass().getSimpleName() + ": " + failure.getMessage();
        lastErrorAt = clock.instant();
    }

    public Report report() {
        return new Report(chatModel != null, models.provider(), model, modelReady, warmedUp, hint(), lastError, lastErrorAt);
    }

    private String hint() {
        if (chatModel == null) {
            return "AI is off. Add AI_CHAT_PROVIDER=openai and a free GROQ_API_KEY to .env, "
                    + "or use the Ollama profile for a local model (see .env.example).";
        }
        if (modelReady == null) return "Checking the model...";
        if (!modelReady && "ollama".equals(provider)) {
            return "Model " + model + " is not available yet at " + ollamaUrl
                    + ". First start downloads it: docker compose logs -f ollama-init";
        }
        if (!modelReady) return "Set GROQ_API_KEY in .env for local Groq, or OPENAI_API_KEY in assistant-settings on Kubernetes.";
        if (!warmedUp) return "Model found, loading it into memory...";
        return "ollama".equals(provider)
                ? "Ready. On a CPU expect 10-60 s per answer; pick a smaller model above if it is slow."
                : "Ready.";
    }

    /** @param modelReady null until checked; false if missing or unreachable */
    public record Report(boolean aiEnabled, String chatProvider, String chatModel, Boolean modelReady,
                         boolean warmedUp, String hint, String lastError, Instant lastErrorAt) {
    }
}
