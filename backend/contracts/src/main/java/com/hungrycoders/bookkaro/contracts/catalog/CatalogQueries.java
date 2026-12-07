package com.hungrycoders.bookkaro.contracts.catalog;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * What other services (the assistant) may ask catalog-service over HTTP.
 *
 * <p>Pattern: <b>Facade</b> + <b>Port</b>. Callers do not know about JPA entities or repositories;
 * they get immutable snapshots. That is exactly the shape a REST call between microservices returns.
 */
public interface CatalogQueries {

    Optional<ShowSnapshot> findShow(long showId);

    List<MovieCard> searchMovies(String city, String query, String language, String genre);

    List<ShowSnapshot> findShows(String city, Long movieId, LocalDate date);

    List<String> cityNames();

    /** Every movie title (the chat assistant uses it to spot a movie name in a sentence). */
    List<String> movieTitles();

    record ShowSnapshot(long showId, long movieId, String movieTitle, String certificate, String language,
                        String format, long venueId, String venueName, String city, String screenName,
                        LocalDateTime startTime, LocalDateTime endTime, String status) {
    }

    record MovieCard(long id, String title, String certificate, int durationMinutes, List<String> languages,
                     List<String> genres, double rating, String posterColor, String posterUrl) {
    }
}
