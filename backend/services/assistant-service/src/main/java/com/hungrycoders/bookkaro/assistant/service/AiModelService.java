package com.hungrycoders.bookkaro.assistant.service;

import com.hungrycoders.bookkaro.assistant.config.AssistantProperties;
import com.hungrycoders.bookkaro.common.error.BookKaroException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.env.Environment;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Which AI models can the customer pick? Smaller models answer much faster on a laptop but follow
 * instructions less reliably - the chat lets the user choose (e.g. qwen2.5:1.5b when 3b feels slow).
 *
 * <p>For Ollama the list = models already downloaded + a few suggested ones an admin can download
 * (Admin &gt; AI &amp; RAG). For OpenAI it is the configured list. The chosen model is sent with each chat
 * message and validated here, so nobody can make the server call a model we did not offer.
 */
@Service
public class AiModelService {

    private static final Logger log = LoggerFactory.getLogger(AiModelService.class);
    private static final Pattern MODEL_NAME = Pattern.compile("^[a-z0-9][a-z0-9._:/-]{1,60}$");
    private static final Map<String, String> NOTES = Map.of(
            "qwen2.5:0.5b", "fastest (~0.4 GB), basic answers, often skips tools",
            "qwen2.5:1.5b", "light (~1 GB) - Docker default, fine for simple questions",
            "qwen2.5:3b", "balanced (~2 GB), better with tools",
            "llama3.2:3b", "balanced alternative (~2 GB)",
            "qwen2.5:7b", "best for booking by chat (~4.7 GB, 16 GB RAM)",
            "gpt-4o-mini", "fast and reliable (OpenAI, paid)",
            "openai/gpt-oss-20b", "free on Groq, very fast, good with tools",
            "openai/gpt-oss-120b", "free on Groq, smarter, lower daily limit");

    private final boolean enabled;
    private final String provider;
    private final String label;            // what the UI shows: "groq", "gemini", "ollama"...
    private final String defaultModel;
    private final String fallbackModel;    // optional, e.g. qwen2.5:1.5b; blank = pick the next smaller downloaded model
    private final String ollamaUrl;
    private final AssistantProperties props;
    private final RestClient quick;                     // short timeouts: listing models
    private final RestClient slow;                      // no read timeout: downloading a model takes minutes
    private final Set<String> downloading = ConcurrentHashMap.newKeySet();
    private final Map<String, String> downloadErrors = new ConcurrentHashMap<>();

    AiModelService(ObjectProvider<ChatModel> chatModel, Environment env, AssistantProperties props) {
        this.enabled = chatModel.getIfAvailable() != null;
        this.provider = enabled ? env.getProperty("spring.ai.model.chat", "unknown") : "none";
        this.label = env.getProperty("bookkaro.ai.provider-label", "").isBlank() ? provider
                : env.getProperty("bookkaro.ai.provider-label");
        this.defaultModel = switch (provider) {
            case "ollama" -> env.getProperty("spring.ai.ollama.chat.options.model", "qwen2.5:3b");
            case "openai" -> env.getProperty("spring.ai.openai.chat.model", "gpt-4o-mini");
            default -> null;
        };
        this.ollamaUrl = env.getProperty("spring.ai.ollama.base-url", "http://localhost:11434");
        this.fallbackModel = env.getProperty("bookkaro.ai.fallback-model", "");
        this.props = props;
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(5));
        this.quick = RestClient.builder().baseUrl(ollamaUrl).requestFactory(factory).build();
        this.slow = RestClient.builder().baseUrl(ollamaUrl).build();
    }

    /** Display name: "ollama", "openai", or a label like "groq" for an OpenAI-compatible API. */
    public String provider() {
        return label;
    }

    /** True for Ollama (runs on this machine, usually a CPU) - false for cloud APIs. */
    public boolean isLocal() {
        return "ollama".equals(provider);
    }

    public String defaultModel() {
        return defaultModel;
    }

    /** Models for the picker, default first. */
    public List<ModelOption> models() {
        if (!enabled) return List.of();
        Map<String, ModelOption> options = new LinkedHashMap<>();
        if ("ollama".equals(provider)) {
            Map<String, Long> installed = installedOllamaModels();
            options.put(defaultModel, option(defaultModel, installed.containsKey(defaultModel), installed.get(defaultModel)));
            installed.forEach((name, size) -> {
                if (!name.contains("embed")) options.putIfAbsent(name, option(name, true, size));
            });
            props.ollamaModels().forEach(name -> options.putIfAbsent(name, option(name, installed.containsKey(name), null)));
        } else {
            options.put(defaultModel, option(defaultModel, true, null));
            props.openaiModels().forEach(name -> options.putIfAbsent(name, option(name, true, null)));
        }
        return List.copyOf(options.values());
    }

    /** The model to use for one chat message: the user's choice if it is offered and ready, else the default. */
    public String resolve(String requested) {
        if (!enabled || requested == null || requested.isBlank() || requested.equals(defaultModel)) return defaultModel;
        var chosen = models().stream().filter(m -> m.name().equals(requested)).findFirst()
                .orElseThrow(() -> BookKaroException.badRequest("Model '" + requested + "' is not offered"));
        if (!chosen.installed()) {
            throw BookKaroException.conflict("Model " + requested + " is not downloaded yet. An admin can download it in Admin > AI & RAG.");
        }
        return requested;
    }

    public boolean isInstalled(String model) {
        if (!"ollama".equals(provider)) return enabled;
        var installed = installedOllamaModels();
        return installed.containsKey(model) || installed.containsKey(model + ":latest");
    }

    /**
     * The model to try when {@code model} is too slow: the configured fallback (bookkaro.ai.fallback-model), else the
     * biggest DOWNLOADED Ollama model that is smaller than it (qwen2.5:3b -> qwen2.5:1.5b -> qwen2.5:0.5b).
     */
    public java.util.Optional<String> smallerModelThan(String model) {
        if (!enabled || model == null) return java.util.Optional.empty();
        if (!fallbackModel.isBlank() && !fallbackModel.equals(model) && isInstalled(fallbackModel)) {
            return java.util.Optional.of(fallbackModel);
        }
        if (!isLocal()) return java.util.Optional.empty();
        Map<String, Long> installed = installedOllamaModels();
        Long size = installed.getOrDefault(model, installed.get(model + ":latest"));
        if (size == null || size == 0) return java.util.Optional.empty();
        return installed.entrySet().stream()
                .filter(e -> !e.getKey().contains("embed") && e.getValue() > 0 && e.getValue() < size)
                .max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey);
    }

    /** Admin: download an Ollama model in the background ("ollama pull"). */
    public void download(String model) {
        if (!"ollama".equals(provider)) throw BookKaroException.badRequest("Downloading models works with Ollama only");
        if (model == null || !MODEL_NAME.matcher(model).matches()) throw BookKaroException.badRequest("Invalid model name");
        if (!downloading.add(model)) return; // already downloading
        downloadErrors.remove(model);
        Thread.ofVirtual().name("ollama-pull-" + model).start(() -> {
            try {
                log.info("Downloading model {} ...", model);
                slow.post().uri("/api/pull").body(Map.of("model", model, "stream", false)).retrieve().toBodilessEntity();
                log.info("Model {} downloaded", model);
            } catch (RuntimeException e) {
                downloadErrors.put(model, e.getMessage());
                log.warn("Model {} download failed: {}", model, e.toString());
            } finally {
                downloading.remove(model);
            }
        });
    }

    /** name -> size in bytes, for models already downloaded in Ollama. Empty when Ollama is unreachable. */
    @SuppressWarnings("unchecked")
    Map<String, Long> installedOllamaModels() {
        try {
            Map<String, Object> body = quick.get().uri("/api/tags").retrieve().body(Map.class);
            Map<String, Long> installed = new LinkedHashMap<>();
            if (body != null && body.get("models") instanceof List<?> models) {
                for (Object m : models) {
                    var model = (Map<String, Object>) m;
                    long size = model.get("size") instanceof Number n ? n.longValue() : 0;
                    installed.put(String.valueOf(model.get("name")), size);
                }
            }
            return installed;
        } catch (RuntimeException e) {
            return Map.of();
        }
    }

    private ModelOption option(String name, boolean installed, Long sizeBytes) {
        String note = NOTES.getOrDefault(name, downloadErrors.containsKey(name) ? "download failed: " + downloadErrors.get(name) : "");
        Double sizeGb = sizeBytes == null || sizeBytes == 0 ? null : Math.round(sizeBytes / 1e8) / 10.0;
        return new ModelOption(name, name.equals(defaultModel), installed, downloading.contains(name), sizeGb, note);
    }

    /** One entry of the model picker. */
    public record ModelOption(String name, boolean isDefault, boolean installed, boolean downloading, Double sizeGb,
                              String note) {
    }
}
