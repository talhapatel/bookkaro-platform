package com.hungrycoders.bookkaro.it;

import com.hungrycoders.bookkaro.booking.entity.ShowSeat;
import com.hungrycoders.bookkaro.booking.repository.ShowSeatRepository;
import com.hungrycoders.bookkaro.catalog.api.CatalogQueries;
import com.hungrycoders.bookkaro.catalog.api.SeatCategory;
import com.hungrycoders.bookkaro.catalog.service.CatalogAdminService;
import com.hungrycoders.bookkaro.catalog.service.CatalogAdminService.MovieSpec;
import com.hungrycoders.bookkaro.catalog.service.CatalogAdminService.RowSpec;
import com.hungrycoders.bookkaro.catalog.entity.Certificate;
import com.hungrycoders.bookkaro.catalog.entity.ScreenType;
import com.hungrycoders.bookkaro.catalog.entity.ShowFormat;
import com.hungrycoders.bookkaro.common.security.Role;
import com.hungrycoders.bookkaro.identity.service.AuthService;
import org.springframework.boot.test.context.TestComponent;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.awaitility.Awaitility.await;

/**
 * Creates test data through the REAL use cases (not SQL inserts), so the tests also exercise
 * validation, events and the outbox exactly like production.
 */
@TestComponent
class TestFixtures {

    private final CatalogAdminService catalog;
    private final AuthService auth;
    private final ShowSeatRepository seats;
    private final CatalogQueries catalogQueries;

    TestFixtures(CatalogAdminService catalog, AuthService auth, ShowSeatRepository seats, CatalogQueries catalogQueries) {
        this.catalogQueries = catalogQueries;
        this.catalog = catalog;
        this.auth = auth;
        this.seats = seats;
    }

    /** A brand-new city/cinema/screen/movie and one show tomorrow at 18:00 with 10 seats. */
    ShowFixture newShow() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        var city = catalog.createCity("City-" + suffix, "Test State");
        var venue = catalog.createVenue(city.getId(), "Cinema-" + suffix, "1 Test Road", List.of("Parking"));
        var screen = catalog.createScreen(venue.getId(), "Audi 1", ScreenType.STANDARD, List.of(
                new RowSpec(SeatCategory.CLASSIC, List.of("A"), 5, List.of(2)),
                new RowSpec(SeatCategory.PRIME, List.of("B"), 5, List.of(2))));
        var movie = catalog.createMovie(new MovieSpec("Movie " + suffix, "Synopsis", 120, Certificate.UA,
                LocalDate.now(), "Director", "Cast", Set.of("Hindi"), Set.of("Drama"), "#123456", null));
        LocalDateTime start = LocalDate.now().plusDays(1).atTime(18, 0);
        var show = catalog.scheduleShow(movie.getId(), screen.getId(), start, "Hindi", ShowFormat.TWO_D,
                Map.of(SeatCategory.CLASSIC, new BigDecimal("200"), SeatCategory.PRIME, new BigDecimal("300")));

        // The seat inventory is built ASYNCHRONOUSLY by the booking module from the ShowScheduled event.
        long showId = show.showId();
        await().atMost(Duration.ofSeconds(15))
                .until(() -> seats.findByShowIdOrderByRowLabelAscSeatNumberAsc(showId).size() == 10);
        List<Long> seatIds = seats.findByShowIdOrderByRowLabelAscSeatNumberAsc(showId).stream().map(ShowSeat::getId).toList();
        return new ShowFixture(showId, movie.getId(), city.getName(), seatIds);
    }

    /** The movie title of a fixture show (unique per test). */
    String movieTitle(ShowFixture show) {
        return catalogQueries.findShow(show.showId()).orElseThrow().movieTitle();
    }

    /** Registers a fresh customer and returns a valid JWT. */
    String customerToken() {
        return token(Role.CUSTOMER);
    }

    String adminToken() {
        return token(Role.ADMIN);
    }

    private String token(Role role) {
        String email = role.name().toLowerCase() + "-" + UUID.randomUUID() + "@it.bookkaro.dev";
        auth.createIfMissing("IT " + role, email, "+91 90000 99999", "Secret@123", role);
        return auth.login(email, "Secret@123").token();
    }

    record ShowFixture(long showId, long movieId, String city, List<Long> seatIds) {
        String seats(int from, int count) {
            return seatIds.subList(from, from + count).toString();
        }
    }
}
