package com.hungrycoders.bookkaro.contracts.catalog;

import com.hungrycoders.bookkaro.common.client.ServiceClient;
import org.springframework.core.ParameterizedTypeReference;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** HTTP client for catalog-service's internal API. Used by the assistant-service. */
public class CatalogClient implements CatalogQueries {

    private final ServiceClient http;

    public CatalogClient(ServiceClient http) {
        this.http = http;
    }

    @Override
    public Optional<ShowSnapshot> findShow(long showId) {
        return http.find(ShowSnapshot.class, "/internal/v1/catalog/shows/{id}", showId);
    }

    @Override
    public List<MovieCard> searchMovies(String city, String query, String language, String genre) {
        return http.getList(new ParameterizedTypeReference<>() { },
                "/internal/v1/catalog/movies?city={city}&q={q}&language={language}&genre={genre}",
                blank(city), blank(query), blank(language), blank(genre));
    }

    @Override
    public List<ShowSnapshot> findShows(String city, Long movieId, LocalDate date) {
        return http.getList(new ParameterizedTypeReference<>() { },
                "/internal/v1/catalog/shows?city={city}&movieId={movieId}&date={date}",
                blank(city), movieId == null ? "" : movieId, date == null ? "" : date);
    }

    @Override
    public List<String> cityNames() {
        return http.getList(new ParameterizedTypeReference<>() { }, "/internal/v1/catalog/cities");
    }

    @Override
    public List<String> movieTitles() {
        return http.getList(new ParameterizedTypeReference<>() { }, "/internal/v1/catalog/movie-titles");
    }

    private static String blank(String value) {
        return value == null ? "" : value;
    }
}
