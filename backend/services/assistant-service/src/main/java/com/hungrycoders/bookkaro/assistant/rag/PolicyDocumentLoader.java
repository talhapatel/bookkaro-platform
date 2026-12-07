package com.hungrycoders.bookkaro.assistant.rag;

import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Step 1 of a RAG pipeline: <b>load and chunk</b> documents.
 *
 * <p>Chunking strategy: split each Markdown file on "## " headings. Small, self-contained chunks
 * retrieve better than whole documents (less noise in the prompt, cheaper tokens).
 * Other common strategies: fixed token windows with overlap, sentence splitting, semantic chunking.
 */
@Component
public class PolicyDocumentLoader {

    private static final String LOCATION = "classpath*:assistant/policies/*.md";

    /** The built-in documents shipped in the jar, chunked. */
    public List<PolicyChunk> loadChunks() {
        List<PolicyChunk> chunks = new ArrayList<>();
        loadBuiltInDocuments().forEach((name, markdown) -> chunks.addAll(chunk(name, markdown)));
        return chunks;
    }

    /** name (file name without .md) -> Markdown text. */
    public Map<String, String> loadBuiltInDocuments() {
        try {
            Map<String, String> documents = new TreeMap<>();
            for (Resource file : new PathMatchingResourcePatternResolver().getResources(LOCATION)) {
                String name = file.getFilename() == null ? "policy" : file.getFilename().replace(".md", "");
                documents.put(name, file.getContentAsString(StandardCharsets.UTF_8));
            }
            return documents;
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read policy documents", e);
        }
    }

    /** Splits on "## " headings. A document without any "## " heading becomes one chunk. */
    public static List<PolicyChunk> chunk(String document, String markdown) {
        List<PolicyChunk> chunks = chunkBySections(document, markdown);
        if (chunks.isEmpty() && !markdown.isBlank()) {
            String title = titleOf(markdown, document);
            String body = markdown.lines().filter(l -> !l.startsWith("# ")).reduce("", (a, b) -> a + b + "\n").trim();
            chunks = List.of(new PolicyChunk(document + "#overview", document, title, title, body));
        }
        return chunks;
    }

    /** The "# Title" line, or the fallback. */
    public static String titleOf(String markdown, String fallback) {
        return markdown.lines().filter(l -> l.startsWith("# ")).map(l -> l.substring(2).trim()).findFirst().orElse(fallback);
    }

    private static List<PolicyChunk> chunkBySections(String document, String markdown) {
        String title = document;
        String section = null;
        StringBuilder body = new StringBuilder();
        List<PolicyChunk> chunks = new ArrayList<>();
        for (String line : markdown.split("\\R")) {
            if (line.startsWith("# ")) {
                title = line.substring(2).trim();
            } else if (line.startsWith("## ")) {
                add(chunks, document, title, section, body);
                section = line.substring(3).trim();
                body.setLength(0);
            } else if (section != null) {
                body.append(line).append('\n');
            }
        }
        add(chunks, document, title, section, body);
        return chunks;
    }

    private static void add(List<PolicyChunk> chunks, String doc, String title, String section, StringBuilder body) {
        if (section == null || body.toString().isBlank()) return;
        String id = doc + "#" + section.toLowerCase().replaceAll("[^a-z0-9]+", "-");
        chunks.add(new PolicyChunk(id, doc, title, section, body.toString().trim()));
    }
}
