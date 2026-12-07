package com.hungrycoders.bookkaro.assistant.rag;

import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Classic information retrieval: TF-IDF vectors + cosine similarity. No AI model needed.
 * Great for understanding what embeddings improve on: "refund" will NOT match "money back" here,
 * but an embedding model knows they mean the same thing.
 */
public class KeywordKnowledgeBase implements PolicyKnowledgeBase {

    private static final Set<String> STOP_WORDS = Set.of("a", "an", "the", "is", "are", "i", "my", "me", "can", "do",
            "does", "to", "of", "for", "in", "on", "and", "or", "what", "how", "if", "it", "be", "will", "with", "you",
            "your", "we", "our", "at", "this", "that", "get", "am", "was", "when", "there", "any");

    private final List<PolicyChunk> chunks;
    private final List<Map<String, Double>> vectors;
    private final Map<String, Double> idf = new HashMap<>();

    public KeywordKnowledgeBase(List<PolicyChunk> chunks) {
        this.chunks = List.copyOf(chunks);
        Map<String, Integer> documentFrequency = new HashMap<>();
        List<Map<String, Integer>> termCounts = this.chunks.stream().map(c -> termCounts(c.indexText())).toList();
        termCounts.forEach(tc -> tc.keySet().forEach(t -> documentFrequency.merge(t, 1, Integer::sum)));
        documentFrequency.forEach((term, df) -> idf.put(term, Math.log(1.0 + (double) this.chunks.size() / df)));
        this.vectors = termCounts.stream().map(this::weigh).toList();
    }

    @Override
    public List<RetrievedChunk> search(String question, int topK) {
        Map<String, Double> query = weigh(termCounts(question));
        return java.util.stream.IntStream.range(0, chunks.size())
                .mapToObj(i -> new RetrievedChunk(chunks.get(i), cosine(query, vectors.get(i))))
                .filter(r -> r.score() > 0.05)
                .sorted(Comparator.comparingDouble(RetrievedChunk::score).reversed())
                .limit(topK)
                .toList();
    }

    @Override
    public String strategyName() {
        return "keyword-tfidf";
    }

    private Map<String, Double> weigh(Map<String, Integer> counts) {
        Map<String, Double> vector = new HashMap<>();
        counts.forEach((term, count) -> vector.put(term, count * idf.getOrDefault(term, 0.0)));
        return vector;
    }

    private static Map<String, Integer> termCounts(String text) {
        return Arrays.stream(text.toLowerCase().split("[^a-z0-9]+"))
                .filter(t -> t.length() > 1 && !STOP_WORDS.contains(t))
                .map(KeywordKnowledgeBase::stem)
                .collect(Collectors.toMap(t -> t, t -> 1, Integer::sum));
    }

    /** Tiny stemmer so "cancelled", "cancelling" and "cancel" match. */
    private static String stem(String word) {
        for (String suffix : List.of("ations", "ation", "ling", "led", "ing", "ed", "es", "s")) {
            if (word.length() > suffix.length() + 3 && word.endsWith(suffix)) {
                return word.substring(0, word.length() - suffix.length());
            }
        }
        return word;
    }

    private static double cosine(Map<String, Double> a, Map<String, Double> b) {
        double dot = 0;
        for (var e : a.entrySet()) dot += e.getValue() * b.getOrDefault(e.getKey(), 0.0);
        double norms = norm(a) * norm(b);
        return norms == 0 ? 0 : dot / norms;
    }

    private static double norm(Map<String, Double> v) {
        return Math.sqrt(v.values().stream().mapToDouble(x -> x * x).sum());
    }
}
