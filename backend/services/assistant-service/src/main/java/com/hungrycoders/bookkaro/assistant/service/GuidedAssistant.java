package com.hungrycoders.bookkaro.assistant.service;

import com.hungrycoders.bookkaro.assistant.dto.ChatIntent;
import com.hungrycoders.bookkaro.assistant.dto.ChatIntent.Type;
import com.hungrycoders.bookkaro.assistant.rag.PolicyKnowledgeBase;
import com.hungrycoders.bookkaro.assistant.rag.RetrievedChunk;
import com.hungrycoders.bookkaro.assistant.service.ChatContext.ListedShow;
import com.hungrycoders.bookkaro.assistant.tools.BookKaroTools;
import com.hungrycoders.bookkaro.assistant.tools.BookKaroTools.HoldResult;
import com.hungrycoders.bookkaro.assistant.tools.BookKaroTools.ShowOption;
import com.hungrycoders.bookkaro.assistant.tools.BookKaroTools.ToolError;
import com.hungrycoders.bookkaro.assistant.tools.ToolFindings;
import com.hungrycoders.bookkaro.assistant.tools.ToolsFactory;
import com.hungrycoders.bookkaro.contracts.booking.BookingQueries.BookingSummary;
import com.hungrycoders.bookkaro.contracts.catalog.CatalogQueries;
import com.hungrycoders.bookkaro.contracts.catalog.CatalogQueries.MovieCard;
import com.hungrycoders.bookkaro.contracts.catalog.CatalogQueries.ShowSnapshot;
import org.springframework.stereotype.Service;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.stream.Collectors;

/**
 * "Guided" chat: the intent is known (rules or one small LLM call), so plain Java does the work -
 * search shows, ask for what is missing, hold seats. Fast and predictable even on a laptop CPU or with
 * NO model at all.
 *
 * <pre>
 *  ChatIntent --> FIND_SHOWS  -> list shows (cards)                      remember them for "the 2nd one"
 *             --> BOOK        -> which show? how many seats? -> holdSeats -> Confirm card (human in the loop)
 *             --> CANCEL      -> requestCancellation                      -> Confirm card
 *             --> POLICY      -> RAG: best policy section (LLM rewrites it when a model is available)
 * </pre>
 * It uses the SAME tools as the LLM agent ({@link BookKaroTools}), so the business rules are shared.
 */
@Service
public class GuidedAssistant {

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("EEE d MMM, h:mm a", Locale.ENGLISH);
    private static final int MAX_LISTED = 5;

    private final CatalogQueries catalog;
    private final ToolsFactory tools;
    private final PolicyKnowledgeBase knowledgeBase;
    private final ChatContextStore contexts;

    GuidedAssistant(CatalogQueries catalog, ToolsFactory tools, PolicyKnowledgeBase knowledgeBase, ChatContextStore contexts) {
        this.catalog = catalog;
        this.tools = tools;
        this.knowledgeBase = knowledgeBase;
        this.contexts = contexts;
    }

    /**
     * @param policyWriter optional LLM: (question, policy text) -> a friendly answer. Null = quote the policy.
     */
    public Result answer(long userId, String conversationKey, String requestCity, ChatIntent intent, String question,
                         ToolFindings findings, BiFunction<String, String, String> policyWriter) {
        ChatContext ctx = contexts.load(conversationKey);
        Turn turn = new Turn(conversationKey, findings, ctx, firstNonBlank(intent.city(), requestCity, ctx.city()),
                tools.forChat(userId, conversationKey, findings));
        return switch (intent.type()) {
            case FIND_SHOWS -> findShows(turn, intent);
            case BOOK -> book(turn, intent);
            case ANSWER -> answerToQuestion(turn, intent);
            case MY_BOOKINGS -> myBookings(turn);
            case CANCEL -> cancel(turn, intent);
            case POLICY -> policy(question, policyWriter, true);
            case GREETING -> new Result(HELP, List.of());
            case UNKNOWN -> policy(question, policyWriter, false);
        };
    }

    // ------------------------------------------------------------------ intents

    private Result findShows(Turn turn, ChatIntent intent) {
        List<ShowSnapshot> shows = search(intent, turn.city());
        if (shows.isEmpty()) return new Result(nothingFound(intent, turn.city()), List.of());
        List<ShowSnapshot> top = shows.subList(0, Math.min(MAX_LISTED, shows.size()));
        remember(turn, top, intent, intent.seats(), null);
        String header = "Here are the next shows" + describe(intent, turn.city()) + ":";
        return new Result(header + "\n" + numbered(top)
                + "\n\nSay \"book 2 seats for the 1st one\", or tap a card to pick seats yourself.", List.of());
    }

    private Result book(Turn turn, ChatIntent intent) {
        // 1. Which show? From the list we showed last ("the 2nd one"), or search.
        List<ShowSnapshot> candidates;
        if (intent.pick() != null && !turn.ctx().listed().isEmpty()) {
            candidates = pickFromListed(turn.ctx(), intent.pick());
        } else {
            ChatIntent search = intent.movie() == null && intent.genre() == null && intent.date() == null
                    && turn.ctx().movie() != null ? withMovie(intent, turn.ctx()) : intent;
            candidates = search(search, turn.city());
        }
        Integer seats = intent.seats() != null ? intent.seats() : turn.ctx().seats();
        String category = intent.category() != null ? intent.category() : turn.ctx().category();
        if (candidates.isEmpty()) return new Result(nothingFound(intent, turn.city()), List.of());
        if (candidates.size() > 1) {
            List<ShowSnapshot> top = candidates.subList(0, Math.min(MAX_LISTED, candidates.size()));
            remember(turn, top, intent, seats, "SHOW");
            return new Result("Which show would you like?\n" + numbered(top)
                    + "\n\nReply with the number (for example \"1\")" + (seats == null ? " and how many seats." : "."),
                    List.of());
        }
        // 2. How many seats?
        ShowSnapshot show = candidates.getFirst();
        if (seats == null) {
            remember(turn, List.of(show), intent, null, "SEATS");
            return new Result("How many seats for " + label(show) + "? (1-10)", List.of());
        }
        return hold(turn, show, seats, category);
    }

    /** The customer answered our last question: a number of seats, or the number of a listed show. */
    private Result answerToQuestion(Turn turn, ChatIntent intent) {
        ChatContext ctx = turn.ctx();
        Integer number = intent.seats() != null ? intent.seats() : intent.pick();
        if ("SEATS".equals(ctx.awaiting()) && number != null && !ctx.listed().isEmpty()) {
            return book(turn, new ChatIntent(Type.BOOK, null, null, null, null, null, null, null, number,
                    intent.category(), 1, null));
        }
        if (!ctx.listed().isEmpty() && intent.pick() != null) {
            return book(turn, new ChatIntent(Type.BOOK, null, null, null, null, null, null, null, intent.seats(),
                    intent.category(), intent.pick(), null));
        }
        return new Result(HELP, List.of());
    }

    private Result hold(Turn turn, ShowSnapshot show, int seats, String category) {
        Object result = turn.tools().holdSeats(show.showId(), seats, category);
        if (result instanceof HoldResult held) {
            contexts.save(turn.key(), ChatContext.EMPTY); // done - the next message starts fresh
            return new Result("I've held your seats: " + held.summary() + ".\nPress \"Confirm & pay\" below (or reply \"yes\") within "
                    + held.holdMinutesLeft() + " minutes. Reply \"no\" to release them.", List.of());
        }
        String error = result instanceof ToolError e ? e.error() : String.valueOf(result);
        return new Result("I couldn't hold seats for " + label(show) + ": " + error, List.of());
    }

    private Result myBookings(Turn turn) {
        Object result = turn.tools().myBookings();
        if (!(result instanceof List<?> list) || list.isEmpty()) return new Result("You have no bookings yet.", List.of());
        String lines = list.stream().map(o -> (BookingSummary) o)
                .map(b -> "- " + b.bookingRef() + ": " + b.movieTitle() + ", " + b.venueName() + ", "
                        + WHEN.format(b.showTime()) + ", seats " + String.join(" ", b.seats()) + " - " + b.status())
                .collect(Collectors.joining("\n"));
        return new Result("Your recent bookings:\n" + lines, List.of());
    }

    private Result cancel(Turn turn, ChatIntent intent) {
        Object result = turn.tools().myBookings();
        if (!(result instanceof List<?> list)) return new Result("Please sign in first.", List.of());
        var booking = list.stream().map(o -> (BookingSummary) o)
                .filter(b -> intent.bookingRef() == null ? "CONFIRMED".equals(b.status()) : b.bookingRef().equals(intent.bookingRef()))
                .findFirst();
        if (booking.isEmpty()) return new Result("I couldn't find a confirmed booking to cancel.", List.of());
        Object proposal = turn.tools().requestCancellation(booking.get().bookingId());
        if (proposal instanceof BookKaroTools.CancellationProposal p) {
            return new Result(p.summary() + "\nPress \"Yes, cancel booking\" below (or reply \"yes\") to confirm.", List.of());
        }
        return new Result(proposal instanceof ToolError e ? e.error() : "That booking can't be cancelled.", List.of());
    }

    private Result policy(String question, BiFunction<String, String, String> policyWriter, boolean policyAsked) {
        List<RetrievedChunk> found = AssistantService.relevant(knowledgeBase.search(question, 3));
        boolean confident = !found.isEmpty() && (policyAsked || found.getFirst().score() >= 0.3);
        if (!confident) return new Result(HELP, List.of());
        List<String> sources = found.stream().map(r -> r.chunk().citation()).distinct().toList();
        String context = found.stream().map(r -> "[" + r.chunk().citation() + "]\n" + r.chunk().content())
                .collect(Collectors.joining("\n\n"));
        if (policyWriter != null) {
            String written = policyWriter.apply(question, context);
            if (written != null && !written.isBlank()) return new Result(written.strip(), sources);
        }
        var best = found.getFirst().chunk();
        return new Result("From our " + best.title() + " (" + best.section() + "):\n\n" + best.content(), sources);
    }

    // ------------------------------------------------------------------ helpers

    /** Shows matching the intent, soonest first. Genre/language narrow the movies; a time narrows the start time. */
    private List<ShowSnapshot> search(ChatIntent intent, String city) {
        Long movieId = null;
        if (intent.movie() != null) {
            var movies = catalog.searchMovies(null, intent.movie(), null, null);
            if (movies.isEmpty()) return List.of();
            movieId = movies.getFirst().id();
        }
        Set<Long> allowedMovies = intent.genre() == null && intent.language() == null ? null
                : catalog.searchMovies(city, null, intent.language(), intent.genre()).stream().map(MovieCard::id)
                .collect(Collectors.toSet());
        LocalTime from = intent.timeFrom();
        LocalTime to = intent.timeTo();
        return catalog.findShows(city, movieId, intent.date()).stream()
                .filter(s -> allowedMovies == null || allowedMovies.contains(s.movieId()))
                .filter(s -> intent.language() == null || intent.language().equalsIgnoreCase(s.language()))
                .filter(s -> from == null || !s.startTime().toLocalTime().isBefore(from))
                .filter(s -> to == null || !s.startTime().toLocalTime().isAfter(to))
                .sorted(Comparator.comparing(ShowSnapshot::startTime))
                .toList();
    }

    private List<ShowSnapshot> pickFromListed(ChatContext ctx, int pick) {
        if (pick < 1 || pick > ctx.listed().size()) return List.of();
        return catalog.findShow(ctx.listed().get(pick - 1).showId()).map(List::of).orElse(List.of());
    }

    /** Store the list (for "the 2nd one") and show it as clickable cards in the UI. */
    private void remember(Turn turn, List<ShowSnapshot> shows, ChatIntent intent, Integer seats, String awaiting) {
        List<ListedShow> listed = shows.stream().map(s -> new ListedShow(s.showId(), label(s))).toList();
        contexts.save(turn.key(), new ChatContext(listed, intent.movie() != null ? intent.movie() : turn.ctx().movie(),
                turn.city(), intent.date(), seats, intent.category(), awaiting));
        turn.findings().addShows(shows.stream().map(s -> new ShowOption(s.showId(), s.movieTitle(), s.venueName(), s.city(),
                WHEN.format(s.startTime()), s.language(), s.format())).toList());
        turn.findings().used("findShowtimes");
    }

    private static String numbered(List<ShowSnapshot> shows) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < shows.size(); i++) sb.append(i + 1).append(". ").append(label(shows.get(i))).append('\n');
        return sb.toString().stripTrailing();
    }

    private static String label(ShowSnapshot s) {
        return s.movieTitle() + " - " + s.venueName() + ", " + WHEN.format(s.startTime()) + " (" + s.language() + ", "
                + s.format() + ")";
    }

    private static String describe(ChatIntent i, String city) {
        StringBuilder sb = new StringBuilder();
        if (i.genre() != null) sb.append(" for ").append(i.genre().toLowerCase(Locale.ROOT)).append(" movies");
        if (i.movie() != null) sb.append(" of ").append(i.movie());
        if (i.language() != null) sb.append(" in ").append(i.language());
        if (city != null) sb.append(" in ").append(city);
        if (i.date() != null) sb.append(" on ").append(i.date().format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)));
        return sb.toString();
    }

    private static String nothingFound(ChatIntent i, String city) {
        return "I couldn't find any shows" + describe(i, city) + ". Try another day, city or movie - for example "
                + "\"comedy shows tomorrow\".";
    }

    private static ChatIntent withMovie(ChatIntent i, ChatContext ctx) {
        return new ChatIntent(i.type(), ctx.movie(), i.genre(), i.language(), i.city(), ctx.date(), i.timeFrom(),
                i.timeTo(), i.seats(), i.category(), i.pick(), i.bookingRef());
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) if (v != null && !v.isBlank()) return v;
        return null;
    }

    static final String HELP = """
            I can help with:
            - finding shows: "comedy shows tomorrow in Pune", "what can I watch tonight?"
            - booking: "book 2 seats for RRR tomorrow evening" (you confirm the payment)
            - your bookings: "show my bookings", "cancel my latest booking"
            - questions: "refund if I cancel 5 hours before?\"""";

    /** Everything one chat turn needs. */
    private record Turn(String key, ToolFindings findings, ChatContext ctx, String city, BookKaroTools tools) {
    }

    /** The text answer + policy sections it was based on. Show cards / confirm cards are in the ToolFindings. */
    public record Result(String answer, List<String> sources) {
    }
}
