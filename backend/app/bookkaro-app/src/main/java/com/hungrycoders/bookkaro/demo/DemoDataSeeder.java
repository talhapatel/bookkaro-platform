package com.hungrycoders.bookkaro.demo;

import com.hungrycoders.bookkaro.booking.service.OfferService;
import com.hungrycoders.bookkaro.booking.entity.Coupon;
import com.hungrycoders.bookkaro.catalog.api.SeatCategory;
import com.hungrycoders.bookkaro.catalog.service.CatalogAdminService;
import com.hungrycoders.bookkaro.catalog.service.CatalogAdminService.MovieSpec;
import com.hungrycoders.bookkaro.catalog.service.CatalogAdminService.RowSpec;
import com.hungrycoders.bookkaro.catalog.service.CatalogBrowseService;
import com.hungrycoders.bookkaro.catalog.dto.CatalogViews.MovieCardView;
import com.hungrycoders.bookkaro.catalog.entity.Certificate;
import com.hungrycoders.bookkaro.catalog.entity.ScreenType;
import com.hungrycoders.bookkaro.catalog.entity.ShowFormat;
import com.hungrycoders.bookkaro.common.cluster.ClusterLock;
import com.hungrycoders.bookkaro.common.security.Role;
import com.hungrycoders.bookkaro.identity.service.AuthService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Fills an empty database with realistic DUMMY data so anyone can play with BookKaro immediately.
 *
 * <p>It deliberately goes through the normal use-case services (not SQL inserts), so seeding exercises
 * the real flow: scheduling a show publishes ShowScheduled -> the booking module builds the seat
 * inventory from the event. On every start it tops up shows for the next {@value #DAYS_AHEAD} days,
 * so the demo never runs out of future showtimes.
 *
 * <p>Movies are real, well-known titles (public facts, our own synopses). Cinemas, shows, prices and users are made up.
 */
@Component
@ConditionalOnProperty(name = "bookkaro.demo.enabled", havingValue = "true")
class DemoDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);
    static final int DAYS_AHEAD = 4;
    private static final List<LocalTime> SLOTS = List.of(LocalTime.of(10, 0), LocalTime.of(13, 30),
            LocalTime.of(17, 0), LocalTime.of(20, 30));

    /**
     * Poster images hosted by TMDB (themoviedb.org) - we only store the LINK, the image stays on their CDN.
     * Checked to load on 7 Dec 2026. An admin can change any of them in Admin > Movies.
     */
    private static final String TMDB_IMAGES = "https://image.tmdb.org/t/p/w500/";
    private static final Map<String, String> POSTERS = Map.ofEntries(
            Map.entry("RRR", TMDB_IMAGES + "wE0I6efAW4cDDmZQWtwZMOW44EJ.jpg"),
            Map.entry("3 Idiots", TMDB_IMAGES + "66A9MqXOyVFCssoloscw79z8Tew.jpg"),
            Map.entry("Dangal", TMDB_IMAGES + "cJRPOLEexI7qp2DKtFfCh7YaaUG.jpg"),
            Map.entry("Baahubali 2: The Conclusion", TMDB_IMAGES + "21sC2assImQIYCEDA84Qh9d1RsK.jpg"),
            Map.entry("K.G.F: Chapter 2", TMDB_IMAGES + "khNVygolU0TxLIDWff5tQlAhZ23.jpg"),
            Map.entry("Kantara", TMDB_IMAGES + "jIsKmkxMzdCZ0Ux1GVSnu8m6Na6.jpg"),
            Map.entry("Vikram", TMDB_IMAGES + "774UV1aCURb4s4JfEFg3IEMu5Zj.jpg"),
            Map.entry("Drishyam", TMDB_IMAGES + "gPBldHTnqpgsrnDnSrAlFwE6Q1t.jpg"),
            Map.entry("Sairat", TMDB_IMAGES + "d8K4ZI1RSxMkIIwu5cuvZmzwohq.jpg"),
            Map.entry("Stree", TMDB_IMAGES + "euhgW6hpDYw7nxFDjqHn0eKvQPX.jpg"),
            Map.entry("Interstellar", TMDB_IMAGES + "yQvGrMoipbRoddT0ZR8tPoR7NfX.jpg"),
            Map.entry("Inception", TMDB_IMAGES + "ljsZTbVsrQSqZgWeep2B1QiDKuh.jpg"),
            Map.entry("Coco", TMDB_IMAGES + "6Ryitt95xrO8KXuqRGm1fUuNwqF.jpg"));

    private final CatalogAdminService catalogAdmin;
    private final CatalogBrowseService catalog;
    private final AuthService auth;
    private final OfferService offers;
    private final Clock clock;
    private final ClusterLock clusterLock;

    DemoDataSeeder(CatalogAdminService catalogAdmin, CatalogBrowseService catalog, AuthService auth,
                   OfferService offers, Clock clock, ClusterLock clusterLock) {
        this.catalogAdmin = catalogAdmin;
        this.catalog = catalog;
        this.auth = auth;
        this.offers = offers;
        this.clock = clock;
        this.clusterLock = clusterLock;
    }

    /**
     * With several replicas (Kubernetes!) every instance starts this seeder at the same time. The cluster
     * lock lets exactly one of them seed; the others skip - no duplicate cities, no unique-key crash.
     */
    @Override
    public void run(ApplicationArguments args) {
        boolean ran = clusterLock.runExclusively("demo-data-seeder", this::seed);
        if (!ran) log.info("Another instance is seeding demo data - skipping here");
    }

    private void seed() {
        seedUsers();
        seedOffers();
        if (catalog.cities().isEmpty()) {
            seedCatalog();
        }
        addMissingPosters();
        int scheduled = topUpShows();
        log.info("Demo data ready: {} new shows scheduled. Login as demo@bookkaro.dev / Demo@1234 or admin@bookkaro.dev / Admin@1234",
                scheduled);
    }

    private void seedUsers() {
        auth.createIfMissing("BookKaro Admin", "admin@bookkaro.dev", "+91 90000 00001", "Admin@1234", Role.ADMIN);
        auth.createIfMissing("Demo User", "demo@bookkaro.dev", "+91 90000 00002", "Demo@1234", Role.CUSTOMER);
        auth.createIfMissing("Priya Sharma", "priya@bookkaro.dev", "+91 90000 00003", "Priya@1234", Role.CUSTOMER);
    }

    private void seedOffers() {
        LocalDate until = LocalDate.now(clock).plusYears(1);
        offers.createIfMissing("FIRST50", "50% off your tickets, up to Rs 150", Coupon.Type.PERCENTAGE,
                new BigDecimal("50"), new BigDecimal("150"), new BigDecimal("200"), until);
        offers.createIfMissing("WEEKEND20", "20% off, up to Rs 200 on orders above Rs 300", Coupon.Type.PERCENTAGE,
                new BigDecimal("20"), new BigDecimal("200"), new BigDecimal("300"), until);
        offers.createIfMissing("FLAT100", "Flat Rs 100 off on tickets worth Rs 500+", Coupon.Type.FLAT,
                new BigDecimal("100"), null, new BigDecimal("500"), until);
    }

    // ------------------------------------------------------------------ static catalog

    private record VenueSeed(String name, String address, List<String> amenities, boolean hasImax) {
    }

    private void seedCatalog() {
        Map<String, String> cities = new java.util.LinkedHashMap<>();
        cities.put("Mumbai", "Maharashtra");
        cities.put("Delhi", "Delhi");
        cities.put("Bengaluru", "Karnataka");
        cities.put("Pune", "Maharashtra");
        cities.put("Hyderabad", "Telangana");

        Map<String, List<VenueSeed>> venues = Map.of(
                "Mumbai", List.of(
                        new VenueSeed("Cineverse: Lower Parel", "Phoenix Market Mall, Lower Parel", List.of("Parking", "Food Court", "Wheelchair Access"), true),
                        new VenueSeed("StarLight Cinemas: Andheri West", "Link Road, Andheri West", List.of("Parking", "M-Ticket"), false)),
                "Delhi", List.of(
                        new VenueSeed("Galaxy Multiplex: Saket", "Select Mall, Saket", List.of("Parking", "Food Court", "Recliners"), true),
                        new VenueSeed("Reel Palace: Connaught Place", "Inner Circle, Connaught Place", List.of("Metro Nearby", "M-Ticket"), false)),
                "Bengaluru", List.of(
                        new VenueSeed("Cineverse: Koramangala", "Forum Mall, Koramangala", List.of("Parking", "Food Court"), true),
                        new VenueSeed("StarLight Cinemas: Whitefield", "ITPL Main Road, Whitefield", List.of("Parking", "Wheelchair Access"), false)),
                "Pune", List.of(
                        new VenueSeed("Galaxy Multiplex: Viman Nagar", "Phoenix Marketcity, Viman Nagar", List.of("Parking", "Food Court", "Recliners"), true),
                        new VenueSeed("Reel Palace: FC Road", "Fergusson College Road, Shivajinagar", List.of("M-Ticket"), false)),
                "Hyderabad", List.of(
                        new VenueSeed("Cineverse: Hitech City", "Inorbit Mall, Madhapur", List.of("Parking", "Food Court", "Wheelchair Access"), true),
                        new VenueSeed("StarLight Cinemas: Banjara Hills", "Road No. 1, Banjara Hills", List.of("Parking"), false)));

        cities.forEach((cityName, state) -> {
            var city = catalogAdmin.createCity(cityName, state);
            for (VenueSeed seed : venues.get(cityName)) {
                var venue = catalogAdmin.createVenue(city.getId(), seed.name(), seed.address(), seed.amenities());
                catalogAdmin.createScreen(venue.getId(), "Audi 1", ScreenType.STANDARD, List.of(
                        new RowSpec(SeatCategory.CLASSIC, List.of("A", "B", "C", "D"), 14, List.of(3, 11)),
                        new RowSpec(SeatCategory.PRIME, List.of("E", "F", "G", "H"), 14, List.of(3, 11)),
                        new RowSpec(SeatCategory.RECLINER, List.of("J"), 8, List.of(4))));
                if (seed.hasImax()) {
                    catalogAdmin.createScreen(venue.getId(), "IMAX", ScreenType.IMAX, List.of(
                            new RowSpec(SeatCategory.CLASSIC, List.of("A", "B", "C", "D", "E"), 16, List.of(4, 12)),
                            new RowSpec(SeatCategory.PRIME, List.of("F", "G", "H", "I"), 16, List.of(4, 12)),
                            new RowSpec(SeatCategory.RECLINER, List.of("J", "K"), 10, List.of(5))));
                } else {
                    catalogAdmin.createScreen(venue.getId(), "Audi 2", ScreenType.DOLBY_ATMOS, List.of(
                            new RowSpec(SeatCategory.CLASSIC, List.of("A", "B", "C"), 12, List.of(6)),
                            new RowSpec(SeatCategory.PRIME, List.of("D", "E", "F", "G"), 12, List.of(6)),
                            new RowSpec(SeatCategory.RECLINER, List.of("H"), 6, List.of(3))));
                }
            }
        });

        // Real, well-known movies so the demo feels familiar. Facts (title, year, director, cast, runtime) are public;
        // the one-line synopses are our own. Ratings/votes are made-up BookKaro audience numbers.
        // Real poster images are added at runtime by TmdbPosterService when TMDB_API_KEY is set.
        movie("RRR", "Two real-life revolutionaries, reimagined as friends on opposite sides, take on the British Raj in 1920s India.",
                182, Certificate.UA, LocalDate.of(2022, 3, 25), "S. S. Rajamouli", "N. T. Rama Rao Jr., Ram Charan, Alia Bhatt, Ajay Devgn",
                set("Telugu", "Hindi", "Tamil"), set("Action", "Drama"), "#b45309", POSTERS.get("RRR"), 8.8, 48210);
        movie("3 Idiots", "Two friends search for their long-lost college buddy and remember how he challenged an exam-obsessed engineering college.",
                170, Certificate.UA, LocalDate.of(2009, 12, 25), "Rajkumar Hirani", "Aamir Khan, R. Madhavan, Sharman Joshi, Kareena Kapoor",
                set("Hindi"), set("Comedy", "Drama"), "#0369a1", POSTERS.get("3 Idiots"), 9.1, 61230);
        movie("Dangal", "A former wrestler trains his daughters, against the village's expectations, to win gold for India.",
                161, Certificate.U, LocalDate.of(2016, 12, 23), "Nitesh Tiwari", "Aamir Khan, Fatima Sana Shaikh, Sanya Malhotra, Sakshi Tanwar",
                set("Hindi"), set("Drama", "Family"), "#c2410c", POSTERS.get("Dangal"), 8.9, 52990);
        movie("Baahubali 2: The Conclusion", "Shiva learns the truth about his father Amarendra and the betrayal that cost him the kingdom of Mahishmati.",
                167, Certificate.UA, LocalDate.of(2017, 4, 28), "S. S. Rajamouli", "Prabhas, Rana Daggubati, Anushka Shetty, Ramya Krishnan",
                set("Telugu", "Hindi", "Tamil"), set("Action", "Fantasy"), "#7c2d12", POSTERS.get("Baahubali 2: The Conclusion"), 8.6, 45120);
        movie("K.G.F: Chapter 2", "Rocky now rules the Kolar gold fields, but a ruthless rival and the government want his empire gone.",
                168, Certificate.UA, LocalDate.of(2022, 4, 14), "Prashanth Neel", "Yash, Sanjay Dutt, Raveena Tandon, Srinidhi Shetty",
                set("Kannada", "Hindi", "Telugu", "Tamil"), set("Action", "Drama"), "#78350f", POSTERS.get("K.G.F: Chapter 2"), 8.4, 39870);
        movie("Kantara", "In a coastal Karnataka village, a forest officer, a landlord and a hot-headed buffalo racer clash over sacred land.",
                150, Certificate.UA, LocalDate.of(2022, 9, 30), "Rishab Shetty", "Rishab Shetty, Sapthami Gowda, Kishore, Achyuth Kumar",
                set("Kannada", "Hindi"), set("Action", "Thriller"), "#9a3412", POSTERS.get("Kantara"), 8.7, 28760);
        movie("Vikram", "A special agent investigates a string of masked killings and walks into a war with a drug syndicate.",
                174, Certificate.UA, LocalDate.of(2022, 6, 3), "Lokesh Kanagaraj", "Kamal Haasan, Vijay Sethupathi, Fahadh Faasil",
                set("Tamil", "Telugu", "Hindi"), set("Action", "Thriller"), "#1f2937", POSTERS.get("Vikram"), 8.5, 30150);
        movie("Drishyam", "A cable-TV operator uses everything he learnt from films to protect his family after a fateful night.",
                160, Certificate.UA, LocalDate.of(2013, 12, 19), "Jeethu Joseph", "Mohanlal, Meena, Asha Sarath, Siddique",
                set("Malayalam"), set("Thriller", "Mystery"), "#14532d", POSTERS.get("Drishyam"), 8.9, 22410);
        movie("Sairat", "A rich girl and a fisherman's son fall in love across caste lines in rural Maharashtra.",
                174, Certificate.UA, LocalDate.of(2016, 4, 29), "Nagraj Manjule", "Rinku Rajguru, Akash Thosar",
                set("Marathi"), set("Romance", "Drama"), "#be185d", POSTERS.get("Sairat"), 8.6, 17880);
        movie("Stree", "In a small town, a ghost abducts men at night during a festival, and a gifted tailor gets pulled into the hunt.",
                128, Certificate.UA, LocalDate.of(2018, 8, 31), "Amar Kaushik", "Rajkummar Rao, Shraddha Kapoor, Pankaj Tripathi",
                set("Hindi"), set("Horror", "Comedy"), "#4c1d95", POSTERS.get("Stree"), 7.9, 26340);
        movie("Interstellar", "With Earth dying, a pilot leaves his family to search for a new home through a wormhole near Saturn.",
                169, Certificate.UA, LocalDate.of(2014, 11, 7), "Christopher Nolan", "Matthew McConaughey, Anne Hathaway, Jessica Chastain",
                set("English", "Hindi"), set("Sci-Fi", "Adventure"), "#1d4ed8", POSTERS.get("Interstellar"), 9.0, 57320);
        movie("Inception", "A thief who steals secrets from dreams is hired to plant an idea in someone's mind instead.",
                148, Certificate.UA, LocalDate.of(2010, 7, 16), "Christopher Nolan", "Leonardo DiCaprio, Joseph Gordon-Levitt, Elliot Page",
                set("English"), set("Sci-Fi", "Thriller"), "#334155", POSTERS.get("Inception"), 8.8, 49980);
        movie("Coco", "A boy who dreams of music crosses into the Land of the Dead to uncover his family's story.",
                105, Certificate.U, LocalDate.of(2017, 11, 22), "Lee Unkrich", "Anthony Gonzalez, Gael Garcia Bernal, Benjamin Bratt (voices)",
                set("English", "Hindi"), set("Animation", "Family"), "#0891b2", POSTERS.get("Coco"), 8.7, 21560);
        log.info("Demo catalog created: {} cities, 10 cinemas, 20 screens, 13 movies", cities.size());
    }

    private void movie(String title, String synopsis, int minutes, Certificate cert, LocalDate released, String director,
                       String cast, Set<String> languages, Set<String> genres, String color, String posterUrl,
                       double rating, int votes) {
        var movie = catalogAdmin.createMovie(new MovieSpec(title, synopsis, minutes, cert, released, director, cast,
                languages, genres, color, posterUrl));
        catalogAdmin.seedRating(movie.getId(), rating, votes);
    }

    /** Databases created by an older version have the movies but no images: fill them in (never overwrites). */
    private void addMissingPosters() {
        for (MovieCardView movie : catalogAdmin.allMovies()) {
            String url = POSTERS.get(movie.title());
            if (movie.posterUrl() == null && url != null) catalogAdmin.setPoster(movie.id(), url);
        }
    }

    // ------------------------------------------------------------------ rolling showtimes

    /** Ensures every screen has shows for today + the next days (only slots still in the future). */
    private int topUpShows() {
        List<MovieCardView> movies = catalog.movies(null, null, null, null, PageRequest.of(0, 50)).content();
        if (movies.isEmpty()) return 0;
        LocalDateTime now = LocalDateTime.now(clock);
        int created = 0;
        int venueIndex = 0;
        for (var city : catalog.cities()) {
            for (var venue : catalog.venues(city.name())) {
                var screens = catalogAdmin.screensOf(venue.id());
                for (int day = 0; day < DAYS_AHEAD; day++) {
                    LocalDate date = now.toLocalDate().plusDays(day);
                    Set<Long> screensWithShows = new HashSet<>();
                    catalogAdmin.showsOn(date, venue.id()).forEach(s -> screensWithShows.add(s.screenId()));
                    for (int s = 0; s < screens.size(); s++) {
                        var screen = screens.get(s);
                        if (screensWithShows.contains(screen.id())) continue;
                        for (int slot = 0; slot < SLOTS.size(); slot++) {
                            LocalDateTime start = date.atTime(SLOTS.get(slot));
                            if (!start.isAfter(now.plusMinutes(30))) continue;
                            var movie = movies.get(Math.floorMod(venueIndex * 3 + s * 5 + slot + day * 2, movies.size()));
                            boolean imax = "IMAX".equals(screen.screenType());
                            catalogAdmin.scheduleShow(movie.id(), screen.id(), start, pickLanguage(movie, city.name()),
                                    imax ? ShowFormat.IMAX_2D : ShowFormat.TWO_D, prices(imax, slot >= 2));
                            created++;
                        }
                    }
                }
                venueIndex++;
            }
        }
        return created;
    }

    private static String pickLanguage(MovieCardView movie, String city) {
        String regional = switch (city) {
            case "Hyderabad" -> "Telugu";
            case "Bengaluru" -> "Kannada";
            case "Pune", "Mumbai" -> "Marathi";
            default -> "Hindi";
        };
        if (movie.languages().contains(regional)) return regional;
        if (movie.languages().contains("Hindi")) return "Hindi";
        return movie.languages().getFirst();
    }

    private static Map<SeatCategory, BigDecimal> prices(boolean imax, boolean evening) {
        int bump = evening ? 50 : 0;
        Map<SeatCategory, BigDecimal> prices = new EnumMap<>(SeatCategory.class);
        prices.put(SeatCategory.CLASSIC, BigDecimal.valueOf((imax ? 300 : 180) + bump));
        prices.put(SeatCategory.PRIME, BigDecimal.valueOf((imax ? 420 : 260) + bump));
        prices.put(SeatCategory.RECLINER, BigDecimal.valueOf((imax ? 650 : 450) + bump));
        return prices;
    }

    private static Set<String> set(String... values) {
        return new LinkedHashSet<>(List.of(values));
    }
}
