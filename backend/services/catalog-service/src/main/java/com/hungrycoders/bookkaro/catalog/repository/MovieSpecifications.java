package com.hungrycoders.bookkaro.catalog.repository;

import com.hungrycoders.bookkaro.catalog.entity.Movie;
import com.hungrycoders.bookkaro.catalog.entity.Show;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import org.springframework.data.jpa.domain.Specification;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * <b>Specification</b> pattern: each filter is a small reusable object; the service ANDs together
 * only the filters the user actually sent. No "if city != null then add SQL string" spaghetti.
 */
public final class MovieSpecifications {

    private MovieSpecifications() {
    }

    public static Specification<Movie> matching(String city, String query, String language, String genre,
                                                LocalDateTime now) {
        List<Specification<Movie>> specs = new ArrayList<>();
        if (hasText(city)) specs.add(nowShowingIn(city, now));
        if (hasText(query)) specs.add(titleContains(query));
        if (hasText(language)) specs.add(inLanguage(language));
        if (hasText(genre)) specs.add(ofGenre(genre));
        return specs.isEmpty() ? Specification.unrestricted() : Specification.allOf(specs);
    }

    static Specification<Movie> titleContains(String text) {
        return (movie, query, cb) -> cb.like(cb.lower(movie.get("title")), "%" + text.toLowerCase().trim() + "%");
    }

    static Specification<Movie> inLanguage(String language) {
        return (movie, query, cb) -> {
            query.distinct(true);
            Join<Movie, String> languages = movie.join("languages");
            return cb.equal(cb.lower(languages), language.toLowerCase());
        };
    }

    static Specification<Movie> ofGenre(String genre) {
        return (movie, query, cb) -> {
            query.distinct(true);
            Join<Movie, String> genres = movie.join("genres");
            return cb.equal(cb.lower(genres), genre.toLowerCase());
        };
    }

    /** "Now showing in Mumbai" = there EXISTS an upcoming scheduled show of this movie in a Mumbai venue. */
    static Specification<Movie> nowShowingIn(String city, LocalDateTime now) {
        return (movie, query, cb) -> {
            Subquery<Long> upcoming = query.subquery(Long.class);
            Root<Show> show = upcoming.from(Show.class);
            Join<Object, Object> cityJoin = show.join("screen").join("venue").join("city");
            upcoming.select(show.get("id")).where(
                    cb.equal(show.get("movie"), movie),
                    cb.equal(show.get("status"), Show.Status.SCHEDULED),
                    cb.greaterThan(show.get("startTime"), now),
                    cb.equal(cb.lower(cityJoin.get("name")), city.toLowerCase()));
            return cb.exists(upcoming);
        };
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
