package com.hungrycoders.bookkaro.assistant.service;

import com.hungrycoders.bookkaro.assistant.config.AssistantProperties;
import com.hungrycoders.bookkaro.contracts.catalog.CatalogQueries;
import com.hungrycoders.bookkaro.contracts.catalog.CatalogQueries.MovieCard;
import com.hungrycoders.bookkaro.common.ratelimit.RateLimiter;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Turns free text ("funny hindi movie in pune tonight") into {@link SearchCriteria} using Spring AI structured
 * output ({@code .entity(SearchCriteria.class)}). Falls back to a keyword parser when no model is configured.
 */
@Service
public class SmartSearchService {

    private static final Logger log = LoggerFactory.getLogger(SmartSearchService.class);
    private static final List<String> LANGUAGES = List.of("Hindi", "English", "Tamil", "Telugu", "Marathi",
            "Kannada", "Malayalam", "Bengali");
    private static final List<String> GENRES = List.of("Action", "Comedy", "Drama", "Thriller", "Romance", "Horror",
            "Animation", "Sci-Fi", "Family", "Adventure", "Mystery", "Fantasy");

    private final ChatClient chat;
    private final CatalogQueries catalog;
    private final CircuitBreaker breaker;
    private final RateLimiter rateLimiter;
    private final AssistantProperties props;

    SmartSearchService(ObjectProvider<ChatModel> chatModel, ObjectProvider<ChatClient.Builder> builder,
                       CatalogQueries catalog, CircuitBreakerRegistry breakers, RateLimiter rateLimiter,
                       AssistantProperties props) {
        this.chat = chatModel.getIfAvailable() == null ? null : builder.getObject().build();
        this.catalog = catalog;
        this.breaker = breakers.circuitBreaker("llm");
        this.rateLimiter = rateLimiter;
        this.props = props;
    }

    public SmartSearchResult search(String query, String clientKey) {
        String text = query == null ? "" : query.strip();
        if (text.isEmpty()) return new SmartSearchResult(SearchCriteria.EMPTY, List.of(), "none");
        if (text.length() > 200) text = text.substring(0, 200);
        rateLimiter.check("search:" + clientKey, props.requestsPerMinute() * 2);

        SearchCriteria criteria = null;
        String mode = "ai";
        if (chat != null) {
            criteria = extractWithModel(text);
        }
        if (criteria == null) {
            criteria = extractWithKeywords(text);
            mode = "keywords";
        }
        List<MovieCard> movies = catalog.searchMovies(criteria.city(), criteria.titleKeywords(), criteria.language(),
                criteria.genre());
        if (movies.isEmpty() && criteria.titleKeywords() != null) {
            // no results: retry without the title words
            movies = catalog.searchMovies(criteria.city(), null, criteria.language(), criteria.genre());
        }
        return new SmartSearchResult(criteria, movies, mode);
    }

    private SearchCriteria extractWithModel(String text) {
        String cities = String.join(", ", catalog.cityNames());
        try {
            return breaker.executeCallable(() -> CompletableFuture.supplyAsync(() -> chat.prompt()
                            .system("""
                                    Extract movie search filters from the user's text.
                                    Known cities: %s. Known languages: %s. Known genres: %s.
                                    Use null for anything not mentioned. titleKeywords = words of a specific movie title only,
                                    never generic words like "movie" or "film". Normalise values to the known lists."""
                                    .formatted(cities, LANGUAGES, GENRES))
                            .user(text)
                            .call()
                            .entity(SearchCriteria.class))
                    .get(props.timeout().toSeconds(), TimeUnit.SECONDS));
        } catch (Exception e) {
            log.info("Smart search model unavailable ({}), using keyword parser", e.getClass().getSimpleName());
            return null;
        }
    }

    /** Keyword fallback: matches known cities, languages and genres. */
    SearchCriteria extractWithKeywords(String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        String city = catalog.cityNames().stream().filter(c -> lower.contains(c.toLowerCase())).findFirst().orElse(null);
        String language = LANGUAGES.stream().filter(l -> lower.contains(l.toLowerCase())).findFirst().orElse(null);
        String genre = GENRES.stream()
                .filter(g -> lower.contains(g.toLowerCase()) || (g.equals("Comedy") && lower.contains("funny"))
                        || (g.equals("Horror") && lower.contains("scary")))
                .findFirst().orElse(null);
        boolean hasFilter = city != null || language != null || genre != null;
        return new SearchCriteria(city, language, genre, hasFilter ? null : text);
    }

    /** Structured output target for the LLM. */
    public record SearchCriteria(String city, String language, String genre, String titleKeywords) {
        static final SearchCriteria EMPTY = new SearchCriteria(null, null, null, null);
    }

    public record SmartSearchResult(SearchCriteria understood, List<MovieCard> movies, String mode) {
    }
}
