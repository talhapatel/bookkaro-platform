package com.hungrycoders.bookkaro.contracts.catalog;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/** Read operations other services can call on catalog-service. Returns immutable DTOs, not entities. */
public interface CatalogQueries {

    Optional<ShowSnapshot> findShow(long showId);

    List<MovieCard> searchMovies(String city, String query, String language, String genre);

    List<ShowSnapshot> findShows(String city, Long movieId, LocalDate date);

    List<String> cityNames();

    /** All movie titles; the assistant uses them to detect a movie name in a message. */
    List<String> movieTitles();

    record ShowSnapshot(long showId, long movieId, String movieTitle, String certificate, String language,
                        String format, long venueId, String venueName, String city, String screenName,
                        LocalDateTime startTime, LocalDateTime endTime, String status) {
    }

    record MovieCard(long id, String title, String certificate, int durationMinutes, List<String> languages,
                     List<String> genres, double rating, String posterColor, String posterUrl) {
    }
}
