package com.hungrycoders.bookkaro.catalog.service;

import com.hungrycoders.bookkaro.contracts.catalog.CatalogQueries;
import com.hungrycoders.bookkaro.catalog.repository.CityRepository;
import com.hungrycoders.bookkaro.catalog.entity.City;
import com.hungrycoders.bookkaro.catalog.entity.Movie;
import com.hungrycoders.bookkaro.catalog.repository.MovieRepository;
import com.hungrycoders.bookkaro.catalog.repository.MovieSpecifications;
import com.hungrycoders.bookkaro.catalog.entity.Show;
import com.hungrycoders.bookkaro.catalog.repository.ShowRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/** Implements the {@link CatalogQueries} contract; other services reach it through InternalCatalogController. */
@Service
@Transactional(readOnly = true)
class CatalogQueryService implements CatalogQueries {

    /** How far ahead "upcoming shows" look when no date is given. */
    static final int UPCOMING_DAYS = 7;

    private final ShowRepository shows;
    private final MovieRepository movies;
    private final CityRepository cities;
    private final Clock clock;

    CatalogQueryService(ShowRepository shows, MovieRepository movies, CityRepository cities, Clock clock) {
        this.shows = shows;
        this.movies = movies;
        this.cities = cities;
        this.clock = clock;
    }

    @Override
    public Optional<ShowSnapshot> findShow(long showId) {
        return shows.findDetailed(showId).map(CatalogQueryService::snapshot);
    }

    @Override
    public List<MovieCard> searchMovies(String city, String query, String language, String genre) {
        var spec = MovieSpecifications.matching(city, query, language, genre, LocalDateTime.now(clock));
        return movies.findAll(spec, PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "rating"))).stream()
                .map(CatalogQueryService::card)
                .toList();
    }

    /**
     * Shows that have not started yet.
     * With a date: only that day. Without a date: the next {@value #UPCOMING_DAYS} days.
     */
    @Override
    public List<ShowSnapshot> findShows(String city, Long movieId, LocalDate date) {
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime from = date == null || date.equals(now.toLocalDate()) ? now : date.atStartOfDay();
        LocalDateTime to = date == null
                ? now.toLocalDate().plusDays(UPCOMING_DAYS).atStartOfDay()
                : date.plusDays(1).atStartOfDay();
        return shows.search(movieId, city, null, from, to).stream().limit(30).map(CatalogQueryService::snapshot).toList();
    }

    @Override
    public List<String> cityNames() {
        return cities.findAllByOrderByNameAsc().stream().map(City::getName).toList();
    }

    @Override
    public List<String> movieTitles() {
        return movies.findAll(Sort.by("title")).stream().map(Movie::getTitle).toList();
    }

    private static ShowSnapshot snapshot(Show s) {
        var venue = s.getScreen().getVenue();
        return new ShowSnapshot(s.getId(), s.getMovie().getId(), s.getMovie().getTitle(),
                s.getMovie().getCertificate().name(), s.getLanguage(), s.getFormat().label(), venue.getId(),
                venue.getName(), venue.getCity().getName(), s.getScreen().getName(), s.getStartTime(),
                s.getEndTime(), s.getStatus().name());
    }

    private static MovieCard card(Movie m) {
        return new MovieCard(m.getId(), m.getTitle(), m.getCertificate().name(), m.getDurationMinutes(),
                List.copyOf(m.getLanguages()), List.copyOf(m.getGenres()), m.getRating(), m.getPosterColor(),
                m.getPosterUrl());
    }
}
