package com.hungrycoders.bookkaro.assistant.prompt;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Loads prompt templates from src/main/resources/prompts/*.txt and fills their {placeholders}.
 * Keeping prompts in text files makes them easy to read and change without touching Java code.
 *
 * <pre>
 * prompts.render("chat-system", Map.of("customer", "Talha", "city", "Mumbai", ...))
 * </pre>
 */
@Component
public class PromptTemplates {

    private final Map<String, String> cache = new ConcurrentHashMap<>();

    public String render(String name, Map<String, String> values) {
        String text = cache.computeIfAbsent(name, PromptTemplates::load);
        for (var entry : values.entrySet()) {
            text = text.replace("{" + entry.getKey() + "}", entry.getValue());
        }
        return text;
    }

    private static String load(String name) {
        try {
            return new ClassPathResource("prompts/" + name + ".txt").getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Prompt template not found: prompts/" + name + ".txt", e);
        }
    }
}
