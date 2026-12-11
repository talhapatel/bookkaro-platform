package com.hungrycoders.bookkaro.catalog.service;

import com.hungrycoders.bookkaro.catalog.entity.Movie;
import com.hungrycoders.bookkaro.catalog.repository.MovieRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

/**
 * Looks up posters on TMDB (requires {@code TMDB_API_KEY}) for movies without one, by title and year, and
 * stores the image URL. Without a key it does nothing. TMDB's response format stays inside this class.
 */
@Service
public class TmdbPosterService {

    private static final Logger log = LoggerFactory.getLogger(TmdbPosterService.class);
    private static final String IMAGE_BASE = "https://image.tmdb.org/t/p/w500";

    private final MovieRepository movies;
    private final CatalogAdminService admin;
    private final String apiKey;
    private final RestClient tmdb = RestClient.create("https://api.themoviedb.org/3");

    TmdbPosterService(MovieRepository movies, CatalogAdminService admin, @Value("${bookkaro.catalog.tmdb-api-key:}") String apiKey) {
        this.movies = movies;
        this.admin = admin;
        this.apiKey = apiKey == null ? "" : apiKey.trim();
    }

    /** Runs shortly after startup and then twice a day. */
    @Scheduled(initialDelay = 20_000, fixedDelay = 12 * 60 * 60 * 1000)
    public void fillMissingPosters() {
        if (apiKey.isEmpty()) return;
        int found = 0;
        for (Movie movie : movies.findByPosterUrlIsNull()) {
            try {
                String url = lookup(movie.getTitle(), movie.getReleaseDate() == null ? null : movie.getReleaseDate().getYear());
                if (url != null) {
                    admin.setPoster(movie.getId(), url);
                    found++;
                }
            } catch (RuntimeException e) {
                log.warn("TMDB lookup failed for '{}': {}", movie.getTitle(), e.getMessage());
                return; // invalid key or no network: retry on the next run
            }
        }
        if (found > 0) log.info("TMDB: added {} poster images", found);
    }

    @SuppressWarnings("unchecked")
    String lookup(String title, Integer year) {
        boolean bearer = apiKey.startsWith("eyJ"); // v4 read access token vs v3 API key
        Map<String, Object> body = tmdb.get()
                .uri(b -> {
                    b.path("/search/movie").queryParam("query", title);
                    if (year != null) b.queryParam("year", year);
                    if (!bearer) b.queryParam("api_key", apiKey);
                    return b.build();
                })
                .headers(h -> { if (bearer) h.setBearerAuth(apiKey); })
                .retrieve()
                .body(Map.class);
        if (body == null || !(body.get("results") instanceof List<?> results)) return null;
        return results.stream()
                .map(r -> (Map<String, Object>) r)
                .map(r -> r.get("poster_path"))
                .filter(p -> p instanceof String s && !s.isBlank())
                .map(p -> IMAGE_BASE + p)
                .findFirst().orElse(null);
    }
}
