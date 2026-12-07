package com.hungrycoders.bookkaro.catalog.dto;

import com.hungrycoders.bookkaro.contracts.catalog.SeatCategory;
import com.hungrycoders.bookkaro.catalog.entity.City;
import com.hungrycoders.bookkaro.catalog.entity.Movie;
import com.hungrycoders.bookkaro.catalog.entity.Show;
import com.hungrycoders.bookkaro.catalog.entity.Venue;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * Read models returned by the catalog. Immutable records, Serializable so they can sit in Redis.
 * Mapping entity -> view happens in one place (static {@code from} methods), never in controllers.
 */
public final class CatalogViews {

    private CatalogViews() {
    }

    public record CityView(long id, String name, String state) implements Serializable {
        public static CityView from(City c) {
            return new CityView(c.getId(), c.getName(), c.getState());
        }
    }

    public record MovieCardView(long id, String title, String certificate, int durationMinutes, List<String> languages,
                                List<String> genres, double rating, int votes, String posterColor,
                                String posterUrl, LocalDate releaseDate) implements Serializable {
        public static MovieCardView from(Movie m) {
            return new MovieCardView(m.getId(), m.getTitle(), m.getCertificate().name(), m.getDurationMinutes(),
                    List.copyOf(m.getLanguages()), List.copyOf(m.getGenres()), round(m.getRating()), m.getVotes(),
                    m.getPosterColor(), m.getPosterUrl(), m.getReleaseDate());
        }
    }

    public record MovieDetailView(long id, String title, String synopsis, String certificate, int durationMinutes,
                                  List<String> languages, List<String> genres, double rating, int votes,
                                  String posterColor, String posterUrl, LocalDate releaseDate, String director,
                                  String cast)
            implements Serializable {
        public static MovieDetailView from(Movie m) {
            return new MovieDetailView(m.getId(), m.getTitle(), m.getSynopsis(), m.getCertificate().name(),
                    m.getDurationMinutes(), List.copyOf(m.getLanguages()), List.copyOf(m.getGenres()),
                    round(m.getRating()), m.getVotes(), m.getPosterColor(), m.getPosterUrl(), m.getReleaseDate(),
                    m.getDirector(),
                    m.getCastMembers());
        }
    }

    public record VenueView(long id, String name, String address, String city, List<String> amenities)
            implements Serializable {
        public static VenueView from(Venue v) {
            return new VenueView(v.getId(), v.getName(), v.getAddress(), v.getCity().getName(), v.amenityList());
        }
    }

    /** The BookMyShow "showtimes" page: venues, each with time chips. */
    public record ShowtimesView(long movieId, String movieTitle, String city, LocalDate date,
                                List<LocalDate> availableDates, List<VenueShowtimes> venues) implements Serializable {
    }

    public record VenueShowtimes(long venueId, String venueName, String address, List<String> amenities,
                                 List<ShowtimeChip> shows) implements Serializable {
    }

    public record ShowtimeChip(long showId, LocalDateTime startTime, String language, String format,
                               String screenName, String screenType, BigDecimal minPrice) implements Serializable {
        public static ShowtimeChip from(Show s) {
            return new ShowtimeChip(s.getId(), s.getStartTime(), s.getLanguage(), s.getFormat().label(),
                    s.getScreen().getName(), s.getScreen().getScreenType().name(), s.minPrice());
        }
    }

    public record ShowDetailView(long showId, long movieId, String movieTitle, String certificate, String posterColor,
                                 String posterUrl, int durationMinutes, long venueId, String venueName, String venueAddress, String city,
                                 long screenId, String screenName, String screenType, LocalDateTime startTime, LocalDateTime endTime,
                                 String language, String format, String status, Map<SeatCategory, BigDecimal> prices)
            implements Serializable {
        public static ShowDetailView from(Show s) {
            Movie m = s.getMovie();
            Venue v = s.getScreen().getVenue();
            return new ShowDetailView(s.getId(), m.getId(), m.getTitle(), m.getCertificate().name(),
                    m.getPosterColor(), m.getPosterUrl(), m.getDurationMinutes(), v.getId(), v.getName(), v.getAddress(),
                    v.getCity().getName(), s.getScreen().getId(), s.getScreen().getName(), s.getScreen().getScreenType().name(),
                    s.getStartTime(), s.getEndTime(), s.getLanguage(), s.getFormat().label(), s.getStatus().name(),
                    Map.copyOf(s.getPrices()));
        }
    }

    public record ScreenView(long id, String name, String screenType, int seatCount, List<String> categories) {
    }

    private static double round(double value) {
        return Math.round(value * 10) / 10.0;
    }
}
