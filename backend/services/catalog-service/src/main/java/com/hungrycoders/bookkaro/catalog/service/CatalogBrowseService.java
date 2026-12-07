package com.hungrycoders.bookkaro.catalog.service;

import com.hungrycoders.bookkaro.catalog.config.CatalogCaches;
import com.hungrycoders.bookkaro.catalog.dto.CatalogViews;
import com.hungrycoders.bookkaro.catalog.dto.CatalogViews.CityView;
import com.hungrycoders.bookkaro.catalog.dto.CatalogViews.MovieCardView;
import com.hungrycoders.bookkaro.catalog.dto.CatalogViews.MovieDetailView;
import com.hungrycoders.bookkaro.catalog.dto.CatalogViews.ShowDetailView;
import com.hungrycoders.bookkaro.catalog.dto.CatalogViews.ShowtimeChip;
import com.hungrycoders.bookkaro.catalog.dto.CatalogViews.ShowtimesView;
import com.hungrycoders.bookkaro.catalog.dto.CatalogViews.VenueShowtimes;
import com.hungrycoders.bookkaro.catalog.dto.CatalogViews.VenueView;
import com.hungrycoders.bookkaro.catalog.repository.CityRepository;
import com.hungrycoders.bookkaro.catalog.entity.Movie;
import com.hungrycoders.bookkaro.catalog.repository.MovieRepository;
import com.hungrycoders.bookkaro.catalog.repository.MovieSpecifications;
import com.hungrycoders.bookkaro.catalog.entity.Show;
import com.hungrycoders.bookkaro.catalog.repository.ShowRepository;
import com.hungrycoders.bookkaro.catalog.entity.Venue;
import com.hungrycoders.bookkaro.catalog.repository.VenueRepository;
import com.hungrycoders.bookkaro.common.error.BookKaroException;
import com.hungrycoders.bookkaro.common.web.PageResponse;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * Customer-facing read use cases. Read-only transactions + caching (cache-aside).
 * Cache names are constants in {@link CatalogCaches} so the admin side can evict them.
 */
@Service
@Transactional(readOnly = true)
public class CatalogBrowseService {

    /** How far ahead customers can book. */
    static final int BOOKING_WINDOW_DAYS = 7;

    private final CityRepository cities;
    private final VenueRepository venues;
    private final MovieRepository movies;
    private final ShowRepository shows;
    private final Clock clock;

    CatalogBrowseService(CityRepository cities, VenueRepository venues, MovieRepository movies, ShowRepository shows,
                         Clock clock) {
        this.cities = cities;
        this.venues = venues;
        this.movies = movies;
        this.shows = shows;
        this.clock = clock;
    }

    @Cacheable(CatalogCaches.CITIES)
    public List<CityView> cities() {
        return cities.findAllByOrderByNameAsc().stream().map(CityView::from).toList();
    }

    public PageResponse<MovieCardView> movies(String city, String query, String language, String genre, Pageable page) {
        var spec = MovieSpecifications.matching(city, query, language, genre, LocalDateTime.now(clock));
        return PageResponse.of(movies.findAll(spec, page), MovieCardView::from);
    }

    @Cacheable(CatalogCaches.MOVIE)
    public MovieDetailView movie(long id) {
        return MovieDetailView.from(findMovie(id));
    }

    public List<VenueView> venues(String city) {
        return venues.findByCity(city).stream().map(VenueView::from).toList();
    }

    /** Builds the "pick a cinema and time" page for one movie, city and day. */
    @Cacheable(value = CatalogCaches.SHOWTIMES, key = "#movieId + ':' + #city.toLowerCase() + ':' + #date")
    public ShowtimesView showtimes(long movieId, String city, LocalDate date) {
        Movie movie = findMovie(movieId);
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDate today = now.toLocalDate();
        // All upcoming shows inside the booking window (one query), then group in memory.
        List<Show> upcoming = shows.search(movieId, city, null, now, today.plusDays(BOOKING_WINDOW_DAYS).atStartOfDay());

        var dates = new TreeSet<LocalDate>();
        upcoming.forEach(show -> dates.add(show.getStartTime().toLocalDate()));
        LocalDate day = date != null ? date : (dates.isEmpty() ? today : dates.first());

        Map<Venue, List<ShowtimeChip>> byVenue = new LinkedHashMap<>();
        upcoming.stream()
                .filter(show -> show.getStartTime().toLocalDate().equals(day))
                .forEach(show -> byVenue.computeIfAbsent(show.getScreen().getVenue(), v -> new ArrayList<>())
                        .add(ShowtimeChip.from(show)));

        List<VenueShowtimes> venueRows = byVenue.entrySet().stream()
                .map(e -> new VenueShowtimes(e.getKey().getId(), e.getKey().getName(), e.getKey().getAddress(),
                        e.getKey().amenityList(), List.copyOf(e.getValue())))
                .toList();
        return new ShowtimesView(movieId, movie.getTitle(), city, day, List.copyOf(dates), venueRows);
    }

    public ShowDetailView show(long showId) {
        return shows.findDetailed(showId).map(ShowDetailView::from)
                .orElseThrow(() -> BookKaroException.notFound("Show", showId));
    }

    private Movie findMovie(long id) {
        return movies.findById(id).orElseThrow(() -> BookKaroException.notFound("Movie", id));
    }
}
