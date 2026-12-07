package com.hungrycoders.bookkaro.catalog.service;

import com.hungrycoders.bookkaro.catalog.config.CatalogCaches;
import com.hungrycoders.bookkaro.catalog.dto.CatalogViews;
import com.hungrycoders.bookkaro.contracts.catalog.SeatCategory;
import com.hungrycoders.bookkaro.contracts.catalog.ShowCancelled;
import com.hungrycoders.bookkaro.contracts.catalog.ShowScheduled;
import com.hungrycoders.bookkaro.catalog.dto.CatalogViews.MovieCardView;
import com.hungrycoders.bookkaro.catalog.dto.CatalogViews.ScreenView;
import com.hungrycoders.bookkaro.catalog.dto.CatalogViews.ShowDetailView;
import com.hungrycoders.bookkaro.catalog.entity.Certificate;
import com.hungrycoders.bookkaro.catalog.entity.City;
import com.hungrycoders.bookkaro.catalog.repository.CityRepository;
import com.hungrycoders.bookkaro.catalog.entity.Movie;
import com.hungrycoders.bookkaro.catalog.repository.MovieRepository;
import com.hungrycoders.bookkaro.catalog.entity.Screen;
import com.hungrycoders.bookkaro.catalog.entity.ScreenLayoutBuilder;
import com.hungrycoders.bookkaro.catalog.repository.ScreenRepository;
import com.hungrycoders.bookkaro.catalog.entity.ScreenType;
import com.hungrycoders.bookkaro.catalog.entity.Show;
import com.hungrycoders.bookkaro.catalog.entity.ShowFormat;
import com.hungrycoders.bookkaro.catalog.repository.ShowRepository;
import com.hungrycoders.bookkaro.catalog.entity.Venue;
import com.hungrycoders.bookkaro.catalog.repository.VenueRepository;
import com.hungrycoders.bookkaro.common.error.BookKaroException;
import com.hungrycoders.bookkaro.common.event.EventPublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Caching;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Admin (write) use cases. Every write evicts the caches it could make stale. */
@Service
@Transactional
public class CatalogAdminService {

    private static final Logger log = LoggerFactory.getLogger(CatalogAdminService.class);

    private final CityRepository cities;
    private final VenueRepository venues;
    private final ScreenRepository screens;
    private final MovieRepository movies;
    private final ShowRepository shows;
    private final EventPublisher events;
    private final Clock clock;

    CatalogAdminService(CityRepository cities, VenueRepository venues, ScreenRepository screens,
                        MovieRepository movies, ShowRepository shows, EventPublisher events, Clock clock) {
        this.cities = cities;
        this.venues = venues;
        this.screens = screens;
        this.movies = movies;
        this.shows = shows;
        this.events = events;
        this.clock = clock;
    }

    @CacheEvict(value = CatalogCaches.CITIES, allEntries = true)
    public City createCity(String name, String state) {
        cities.findByNameIgnoreCase(name).ifPresent(c -> {
            throw BookKaroException.conflict("City " + name + " already exists");
        });
        return cities.save(new City(name.trim(), state.trim()));
    }

    public Venue createVenue(long cityId, String name, String address, List<String> amenities) {
        City city = cities.findById(cityId).orElseThrow(() -> BookKaroException.notFound("City", cityId));
        return venues.save(new Venue(city, name.trim(), address.trim(), amenities));
    }

    /** Creates the screen AND all its seats in one transaction (cascade from the aggregate root). */
    public Screen createScreen(long venueId, String name, ScreenType type, List<RowSpec> rows) {
        Venue venue = venues.findById(venueId).orElseThrow(() -> BookKaroException.notFound("Venue", venueId));
        var builder = ScreenLayoutBuilder.forVenue(venue, name.trim(), type);
        rows.forEach(r -> builder.rows(r.category(), r.labels(), r.seatsPerRow(), r.aisleAfter()));
        return screens.save(builder.build());
    }

    @Transactional(readOnly = true)
    public List<ScreenView> screensOf(long venueId) {
        return screens.findByVenueIdOrderByName(venueId).stream()
                .map(s -> new ScreenView(s.getId(), s.getName(), s.getScreenType().name(), s.getSeats().size(),
                        s.categories().stream().map(Enum::name).toList()))
                .toList();
    }

    /** Every movie, also those without upcoming shows (the public list shows only "now showing"). */
    @Transactional(readOnly = true)
    public List<MovieCardView> allMovies() {
        return movies.findAll(Sort.by("title")).stream().map(MovieCardView::from).toList();
    }

    public Movie createMovie(MovieSpec spec) {
        return movies.save(new Movie(spec.title(), spec.synopsis(), spec.durationMinutes(), spec.certificate(),
                spec.releaseDate(), spec.director(), spec.cast(), spec.languages(), spec.genres(), spec.posterColor(), spec.posterUrl()));
    }

    /** Set (or clear, with null) the poster image of a movie. */
    @Caching(evict = {
            @CacheEvict(value = CatalogCaches.MOVIE, key = "#movieId"),
            @CacheEvict(value = CatalogCaches.SHOWTIMES, allEntries = true)})
    public Movie setPoster(long movieId, String posterUrl) {
        Movie movie = movies.findById(movieId).orElseThrow(() -> BookKaroException.notFound("Movie", movieId));
        movie.usePoster(posterUrl == null || posterUrl.isBlank() ? null : posterUrl.trim());
        return movie;
    }

    /** Used by demo data only: start a movie with an existing audience rating. */
    @CacheEvict(value = CatalogCaches.MOVIE, key = "#movieId")
    public void seedRating(long movieId, double rating, int votes) {
        movies.findById(movieId).orElseThrow(() -> BookKaroException.notFound("Movie", movieId)).seedRating(rating, votes);
    }

    @Caching(evict = {
            @CacheEvict(value = CatalogCaches.MOVIE, key = "#movieId"),
            @CacheEvict(value = CatalogCaches.SHOWTIMES, allEntries = true)})
    public Movie updateMovie(long movieId, MovieSpec spec) {
        Movie movie = movies.findById(movieId).orElseThrow(() -> BookKaroException.notFound("Movie", movieId));
        movie.update(spec.title(), spec.synopsis(), spec.durationMinutes(), spec.certificate(), spec.releaseDate(),
                spec.director(), spec.cast(), spec.languages(), spec.genres(), spec.posterColor(), spec.posterUrl());
        return movie;
    }

    /**
     * Schedules a show and announces it. booking-service reacts to {@link ShowScheduled} by
     * creating one "show seat" per physical seat - catalog does not know (or care) that it happens.
     */
    @CacheEvict(value = CatalogCaches.SHOWTIMES, allEntries = true)
    public ShowDetailView scheduleShow(long movieId, long screenId, LocalDateTime start, String language, ShowFormat format,
                             Map<SeatCategory, BigDecimal> prices) {
        Movie movie = movies.findById(movieId).orElseThrow(() -> BookKaroException.notFound("Movie", movieId));
        Screen screen = screens.findWithSeats(screenId).orElseThrow(() -> BookKaroException.notFound("Screen", screenId));

        Show show = Show.schedule(movie, screen, start, language, format, prices, LocalDateTime.now(clock));
        if (shows.overlaps(screenId, show.getStartTime(), show.getEndTime())) {
            throw BookKaroException.conflict("Screen " + screen.getName() + " already has a show in that time slot");
        }
        shows.save(show);

        var seats = screen.getSeats().stream()
                .map(seat -> new ShowScheduled.SeatSpec(seat.getId(), seat.getRowLabel(), seat.getSeatNumber(),
                        seat.getGridColumn(), seat.getCategory(), show.priceFor(seat.getCategory())))
                .toList();
        events.publish(ShowScheduled.of(show.getId(), movie.getTitle(), screen.getVenue().getName(),
                screen.getVenue().getCity().getName(), screen.getName(), show.getStartTime(), seats));
        log.info("Scheduled show {} ({} at {} {})", show.getId(), movie.getTitle(), screen.getVenue().getName(), start);
        return ShowDetailView.from(show);
    }

    /**
     * Returns a VIEW built inside the transaction. (Returning the entity caused a real bug caught by
     * ShowCancellationIT: the controller touched a lazy association after the transaction closed ->
     * LazyInitializationException. Rule: application services return DTOs, never entities.)
     */
    @CacheEvict(value = CatalogCaches.SHOWTIMES, allEntries = true)
    public ShowDetailView cancelShow(long showId, String reason) {
        Show show = shows.findDetailed(showId).orElseThrow(() -> BookKaroException.notFound("Show", showId));
        show.cancel();
        events.publish(ShowCancelled.of(showId, reason));
        return ShowDetailView.from(show);
    }

    @Transactional(readOnly = true)
    public List<ShowDetailView> showsOn(LocalDate date, Long venueId) {
        return shows.search(null, null, venueId, date.atStartOfDay(), date.plusDays(1).atStartOfDay()).stream()
                .map(ShowDetailView::from).toList();
    }

    public record RowSpec(SeatCategory category, List<String> labels, int seatsPerRow, List<Integer> aisleAfter) {
    }

    public record MovieSpec(String title, String synopsis, int durationMinutes, Certificate certificate,
                            LocalDate releaseDate, String director, String cast, Set<String> languages,
                            Set<String> genres, String posterColor, String posterUrl) {
    }
}
