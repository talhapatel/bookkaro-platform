package com.hungrycoders.bookkaro.assistant.tools;

import com.hungrycoders.bookkaro.assistant.service.ActionService;
import com.hungrycoders.bookkaro.assistant.entity.PendingAction;
import com.hungrycoders.bookkaro.contracts.booking.BookingCommands;
import com.hungrycoders.bookkaro.contracts.booking.BookingQueries;
import com.hungrycoders.bookkaro.contracts.catalog.CatalogQueries;
import com.hungrycoders.bookkaro.contracts.catalog.CatalogQueries.MovieCard;
import com.hungrycoders.bookkaro.common.error.BookKaroException;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * Tools exposed to the LLM (Spring AI tool calling) and to MCP clients.
 *
 * <ul>
 *   <li>Read tools: movies, showtimes, seat availability, policies (RAG), the user's bookings.</li>
 *   <li>Prepare tools: {@code holdSeats}, {@code requestCancellation}. They hold seats (released automatically)
 *       and create a {@link PendingAction}; nothing is charged until the user confirms ({@link ActionService}).</li>
 * </ul>
 * Created per chat turn or MCP call by {@link ToolsFactory}, so it carries the caller's identity.
 * Errors are returned as text so the model can react to them.
 */
public class BookKaroTools {

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("EEE d MMM, h:mm a", Locale.ENGLISH);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH);

    private final ToolsFactory deps;
    private final Session session;

    BookKaroTools(ToolsFactory deps, Session session) {
        this.deps = deps;
        this.session = session;
    }

    // --- read tools

    @Tool(description = """
            List movies that have shows coming up. All filters optional. Returns id, title, rating, languages, genres.
            It does NOT return show times: for "tonight", "today", "when is X on" or booking, use findShowtimes.""")
    public List<MovieCard> searchMovies(
            @ToolParam(required = false, description = "City name, e.g. Mumbai") String city,
            @ToolParam(required = false, description = "Words from the movie title") String title,
            @ToolParam(required = false, description = "Language, e.g. Hindi, English, Tamil") String language,
            @ToolParam(required = false, description = "Genre, e.g. Action, Comedy, Drama") String genre) {
        session.findings().used("searchMovies");
        return deps.catalog().searchMovies(blankToNull(city), blankToNull(title), blankToNull(language), blankToNull(genre));
    }

    @Tool(description = """
            Find bookable shows (showId, cinema, time). ALWAYS use this before mentioning any show time.
            Leave date empty to get all upcoming shows (next 7 days).
            If the asked day has no shows, the result has a note and the next available shows instead.""")
    public Showtimes findShowtimes(
            @ToolParam(description = "City name, e.g. Pune") String city,
            @ToolParam(required = false, description = "Movie title or part of it") String movieTitle,
            @ToolParam(required = false, description = "YYYY-MM-DD, 'today', 'tonight', 'tomorrow' or a weekday like 'saturday'") String date) {
        session.findings().used("findShowtimes");

        // 1. Which movie? (none = all movies)
        Long movieId = null;
        if (movieTitle != null && !movieTitle.isBlank()) {
            var movies = deps.catalog().searchMovies(null, movieTitle.trim(), null, null);
            if (movies.isEmpty()) {
                return Showtimes.none("No movie called '" + movieTitle.trim() + "' is showing. Try searchMovies.");
            }
            movieId = movies.getFirst().id();
        }

        // 2. Shows on the asked day (or all upcoming shows when no day was asked)
        LocalDate day = parseDate(date);
        List<ShowOption> shows = showsOn(city, movieId, day);
        if (!shows.isEmpty() || day == null) {
            return remember(new Showtimes(shows.isEmpty() ? "No upcoming shows in the next 7 days." : null, shows));
        }

        // 3. Nothing that day: offer the next available shows, so the customer still gets an answer
        List<ShowOption> upcoming = showsOn(city, movieId, null);
        String note = upcoming.isEmpty()
                ? "No shows on " + DAY.format(day) + " and none in the next 7 days."
                : "No shows on " + DAY.format(day) + ". These are the next available shows.";
        return remember(new Showtimes(note, upcoming));
    }

    // RAG entry point from chat. The LLM gets policy text, and the UI gets the citations separately.
    @Tool(description = """
            Search BookKaro's policies: refunds, cancellation, seat holds, payments, fees, tickets, cinema entry,
            offers, coupons and accounts. Use it for ANY policy question, answer only from what it returns,
            and name the section. Do not use it for movies or show times.""")
    public List<PolicySection> searchPolicies(
            @ToolParam(description = "The policy question in a few words, e.g. 'refund if I cancel'") String question) {
        session.findings().used("searchPolicies");
        List<PolicySection> sections = deps.policies().bestMatches(question).stream()
                .map(match -> new PolicySection(match.chunk().citation(), match.chunk().content()))
                .toList();
        sections.forEach(section -> session.findings().addSource(section.source()));
        return sections;
    }

    @Tool(description = "How many seats are still free for a show, per seat category (CLASSIC, PRIME, RECLINER).")
    public BookingQueries.SeatAvailability checkSeatAvailability(@ToolParam(description = "The showId") long showId) {
        session.findings().used("checkSeatAvailability");
        return deps.bookingQueries().seatAvailability(showId);
    }

    @Tool(description = "The signed-in customer's recent bookings: bookingId, reference, movie, show time, seats, status.")
    public Object myBookings() {
        session.findings().used("myBookings");
        if (session.userId() == null) return SIGN_IN_FIRST;
        return deps.bookingQueries().recentBookings(session.userId(), 5);
    }

    // --- prepare tools (require confirmation)

    @Tool(description = """
            Hold the best available seats together for a show (held for a few minutes, NOT paid yet).
            Use it when the customer clearly asked to book and you know the showId and number of seats.
            The customer must then confirm the payment - never say the booking is confirmed.""")
    public Object holdSeats(
            @ToolParam(description = "The showId from findShowtimes") long showId,
            @ToolParam(description = "Number of seats, 1 to 10") int seats,
            @ToolParam(required = false, description = "CLASSIC, PRIME or RECLINER. Leave empty for best available") String category) {
        session.findings().used("holdSeats");
        if (session.userId() == null) return SIGN_IN_FIRST;
        return attempt(() -> {
            releasePreviousHold(); // changing the seat count releases the previous hold
            var held = deps.bookingCommands().holdBestSeats(session.userId(), showId, seats, blankToNull(category));
            String summary = "%s at %s, %s - seats %s (%s). Total Rs %s".formatted(held.movieTitle(), held.venueName(),
                    WHEN.format(held.showTime()), String.join(", ", held.seats()), held.category(), held.total());
            PendingAction action = deps.actions().create(session.userId(), session.conversationKey(),
                    PendingAction.Type.PAY_BOOKING, held.bookingId(), summary, held.holdExpiresAt());
            session.findings().addAction(action);
            long minutes = Math.max(1, Duration.between(deps.clock().instant(), held.holdExpiresAt()).toMinutes());
            return new HoldResult(action.id().toString(), held.bookingRef(), summary, held.total(), minutes,
                    session.channel().payNextStep);
        });
    }

    @Tool(description = "Prepare cancelling one of the customer's bookings. Shows the refund; the customer must confirm.")
    public Object requestCancellation(@ToolParam(description = "The bookingId from myBookings") long bookingId) {
        session.findings().used("requestCancellation");
        if (session.userId() == null) return SIGN_IN_FIRST;
        return attempt(() -> {
            var quote = deps.bookingCommands().quoteCancellation(session.userId(), bookingId);
            if (!quote.cancellable()) return new ToolError(quote.message());
            String summary = "Cancel %s (%s). Refund: Rs %s - %s".formatted(quote.bookingRef(), quote.movieTitle(),
                    quote.refundAmount(), quote.message());
            PendingAction action = deps.actions().create(session.userId(), session.conversationKey(),
                    PendingAction.Type.CANCEL_BOOKING, bookingId, summary, deps.clock().instant().plus(Duration.ofMinutes(10)));
            session.findings().addAction(action);
            return new CancellationProposal(action.id().toString(), summary, session.channel().cancelNextStep);
        });
    }

    // --- helpers

    private List<ShowOption> showsOn(String city, Long movieId, LocalDate day) {
        return deps.catalog().findShows(blankToNull(city), movieId, day).stream()
                .limit(10)
                .map(s -> new ShowOption(s.showId(), s.movieTitle(), s.venueName(), s.city(), WHEN.format(s.startTime()),
                        s.language(), s.format()))
                .toList();
    }

    /** Shows found are also shown as clickable cards under the answer. */
    private Showtimes remember(Showtimes result) {
        session.findings().addShows(result.shows());
        return result;
    }

    private void releasePreviousHold() {
        deps.actions().latestPending(session.conversationKey())
                .filter(a -> a.type() == PendingAction.Type.PAY_BOOKING)
                .ifPresent(a -> deps.actionService().reject(session.userId(), a.id()));
    }

    /** Maps business errors to a short message for the model. */
    private static Object attempt(Supplier<Object> work) {
        try {
            return work.get();
        } catch (BookKaroException e) {
            return new ToolError(e.getMessage());
        }
    }

    LocalDate parseDate(String text) {
        if (text == null || text.isBlank()) return null;
        LocalDate today = LocalDate.now(deps.clock());
        String value = text.trim().toLowerCase(Locale.ROOT);
        switch (value) {
            case "today", "tonight" -> { return today; }
            case "tomorrow" -> { return today.plusDays(1); }
            default -> { }
        }
        for (DayOfWeek day : DayOfWeek.values()) {
            if (value.startsWith(day.name().toLowerCase(Locale.ROOT).substring(0, 3))) {
                return today.with(TemporalAdjusters.nextOrSame(day));
            }
        }
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException e) {
            return null; // unparseable: no date filter
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static final ToolError SIGN_IN_FIRST = new ToolError("The customer is not signed in. Ask them to sign in first.");

    // --- types

    /** Caller and channel; determines the next-step hint returned to the model. */
    public record Session(Long userId, String conversationKey, Channel channel, ToolFindings findings) {
    }

    public enum Channel {
        CHAT("Tell the customer the seats and total, and that they must press 'Confirm & pay' (or reply 'yes') within the hold time.",
                "Tell the customer the refund and ask them to press 'Yes, cancel booking' (or reply 'yes')."),
        MCP("Show this to the user. Only if they explicitly approve, call confirm_action with this actionId.",
                "Show this to the user. Only if they explicitly approve, call confirm_action with this actionId.");

        final String payNextStep;
        final String cancelNextStep;

        Channel(String payNextStep, String cancelNextStep) {
            this.payNextStep = payNextStep;
            this.cancelNextStep = cancelNextStep;
        }
    }

    /** What findShowtimes returns: the shows, plus a note when they are not for the day asked. */
    public record Showtimes(String note, List<ShowOption> shows) {
        static Showtimes none(String note) {
            return new Showtimes(note, List.of());
        }
    }

    /** One policy section: where it comes from (shown as a source under the answer) and its text. */
    public record PolicySection(String source, String text) {
    }

    /** Compact show summary for the model and the UI cards. */
    public record ShowOption(long showId, String movie, String venue, String city, String startsAt, String language,
                             String format) {
    }

    public record HoldResult(String actionId, String bookingRef, String summary, BigDecimal total,
                             long holdMinutesLeft, String nextStep) {
    }

    public record CancellationProposal(String actionId, String summary, String nextStep) {
    }

    public record ToolError(String error) {
    }
}
