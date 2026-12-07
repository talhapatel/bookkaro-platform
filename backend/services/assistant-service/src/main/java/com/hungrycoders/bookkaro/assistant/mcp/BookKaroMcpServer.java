package com.hungrycoders.bookkaro.assistant.mcp;

import com.hungrycoders.bookkaro.assistant.service.ActionService;
import com.hungrycoders.bookkaro.assistant.rag.PolicyDocument;
import com.hungrycoders.bookkaro.assistant.rag.PolicyDocumentService;
import com.hungrycoders.bookkaro.assistant.rag.PolicyKnowledgeBase;
import com.hungrycoders.bookkaro.assistant.tools.BookKaroTools;
import com.hungrycoders.bookkaro.assistant.tools.ToolsFactory;
import com.hungrycoders.bookkaro.contracts.booking.BookingQueries;
import com.hungrycoders.bookkaro.contracts.catalog.CatalogQueries;
import com.hungrycoders.bookkaro.contracts.catalog.CatalogQueries.MovieCard;
import com.hungrycoders.bookkaro.common.error.BookKaroException;
import com.hungrycoders.bookkaro.common.security.AuthenticatedUser;
import io.modelcontextprotocol.spec.McpSchema.GetPromptResult;
import io.modelcontextprotocol.spec.McpSchema.PromptMessage;
import io.modelcontextprotocol.spec.McpSchema.Role;
import io.modelcontextprotocol.spec.McpSchema.TextContent;
import org.springframework.ai.mcp.annotation.McpArg;
import org.springframework.ai.mcp.annotation.McpPrompt;
import org.springframework.ai.mcp.annotation.McpResource;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpTool.McpAnnotations;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * BookKaro as an <b>MCP server</b> (Model Context Protocol) at {@code /api/v1/mcp}: any MCP client - Claude
 * Desktop, an IDE agent, MCP Inspector - can use BookKaro without custom integration code.
 *
 * <p>MCP has three kinds of building blocks, all shown here:
 * <ul>
 *   <li><b>Tools</b> - functions the AI may call. Each carries <i>hints</i> (readOnly / destructive / idempotent)
 *       so a client can ask the human before running a risky one.</li>
 *   <li><b>Resources</b> - read-only documents the client can attach as context (our policies).</li>
 *   <li><b>Prompts</b> - reusable prompt templates the user can pick from a menu ("Plan a movie night").</li>
 * </ul>
 *
 * <p>This class is a thin <b>Adapter</b>: the real work is in {@link BookKaroTools} - the SAME code the in-app
 * chat uses. Who is calling? An optional {@code Authorization: Bearer <JWT>} header (the normal login token).
 * Without it, only the public read tools return data.
 */
@Component
public class BookKaroMcpServer {

    private final ToolsFactory tools;
    private final ActionService actions;
    private final PolicyKnowledgeBase knowledgeBase;
    private final CatalogQueries catalog;
    private final PolicyDocumentService documents;

    BookKaroMcpServer(ToolsFactory tools, ActionService actions, PolicyKnowledgeBase knowledgeBase,
                      CatalogQueries catalog, PolicyDocumentService documents) {
        this.tools = tools;
        this.actions = actions;
        this.knowledgeBase = knowledgeBase;
        this.catalog = catalog;
        this.documents = documents;
    }

    // ================================================================== TOOLS: read-only

    @McpTool(name = "search_movies", title = "Search movies",
            description = "Search movies now showing. All filters are optional.",
            annotations = @McpAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true, openWorldHint = false))
    public List<MovieCard> searchMovies(
            @McpToolParam(required = false, description = "City, e.g. Mumbai") String city,
            @McpToolParam(required = false, description = "Words from the title") String title,
            @McpToolParam(required = false, description = "Language, e.g. Hindi") String language,
            @McpToolParam(required = false, description = "Genre, e.g. Action") String genre) {
        return caller().searchMovies(city, title, language, genre);
    }

    @McpTool(name = "find_showtimes", title = "Find showtimes",
            description = "Bookable shows with showId, cinema and start time.",
            annotations = @McpAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true, openWorldHint = false))
    public List<BookKaroTools.ShowOption> findShowtimes(
            @McpToolParam(description = "City, e.g. Pune") String city,
            @McpToolParam(required = false, description = "Movie title or part of it") String movieTitle,
            @McpToolParam(required = false, description = "YYYY-MM-DD, today, tomorrow or a weekday") String date) {
        return caller().findShowtimes(city, movieTitle, date);
    }

    @McpTool(name = "seat_availability", title = "Seat availability",
            description = "Free seats for a show, per category.",
            annotations = @McpAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true, openWorldHint = false))
    public BookingQueries.SeatAvailability seatAvailability(@McpToolParam(description = "showId") long showId) {
        return caller().checkSeatAvailability(showId);
    }

    @McpTool(name = "search_policies", title = "Search policies (RAG)",
            description = "Semantic search over BookKaro policies: refunds, cancellation, seat holds, payments, offers.",
            annotations = @McpAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true, openWorldHint = false))
    public List<String> searchPolicies(@McpToolParam(description = "The question") String question) {
        return knowledgeBase.search(question, 3).stream()
                .map(r -> "[" + r.chunk().citation() + "] " + r.chunk().content())
                .toList();
    }

    @McpTool(name = "my_bookings", title = "My bookings",
            description = "The signed-in user's recent bookings. Needs Authorization: Bearer <token>.",
            annotations = @McpAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true, openWorldHint = false))
    public Object myBookings() {
        return caller().myBookings();
    }

    // ================================================================== TOOLS: prepare -> confirm (two-step)

    @McpTool(name = "hold_seats", title = "Hold seats",
            description = "Holds the best seats together for a few minutes and returns an actionId. Nothing is paid "
                    + "until confirm_action is called with that actionId. Needs a Bearer token.",
            annotations = @McpAnnotations(readOnlyHint = false, destructiveHint = false, idempotentHint = false, openWorldHint = false))
    public Object holdSeats(@McpToolParam(description = "showId from find_showtimes") long showId,
                            @McpToolParam(description = "Number of seats, 1-10") int seats,
                            @McpToolParam(required = false, description = "CLASSIC, PRIME or RECLINER") String category) {
        return caller().holdSeats(showId, seats, category);
    }

    @McpTool(name = "request_cancellation", title = "Request cancellation",
            description = "Shows the refund for cancelling a booking and returns an actionId to confirm. Needs a Bearer token.",
            annotations = @McpAnnotations(readOnlyHint = false, destructiveHint = false, idempotentHint = false, openWorldHint = false))
    public Object requestCancellation(@McpToolParam(description = "bookingId from my_bookings") long bookingId) {
        return caller().requestCancellation(bookingId);
    }

    @McpTool(name = "confirm_action", title = "Confirm (pays / cancels)",
            description = "Executes a prepared action: pays a hold with the SANDBOX test card, or cancels a booking. "
                    + "Call ONLY after the human explicitly approved it.",
            annotations = @McpAnnotations(readOnlyHint = false, destructiveHint = true, idempotentHint = true, openWorldHint = false))
    public ActionService.ActionResult confirmAction(@McpToolParam(description = "actionId") String actionId) {
        return actions.confirm(requireUser().id(), UUID.fromString(actionId));
    }

    @McpTool(name = "reject_action", title = "Reject a prepared action",
            description = "Drops a prepared action. For a seat hold, the seats are released.",
            annotations = @McpAnnotations(readOnlyHint = false, destructiveHint = false, idempotentHint = true, openWorldHint = false))
    public ActionService.ActionResult rejectAction(@McpToolParam(description = "actionId") String actionId) {
        return actions.reject(requireUser().id(), UUID.fromString(actionId));
    }

    // ================================================================== RESOURCES

    @McpResource(uri = "bookkaro://policies", name = "policy-index", title = "BookKaro policies",
            description = "List of policy documents. Read one with bookkaro://policies/{document}.",
            mimeType = "text/markdown")
    public String policyIndex() {
        return documents.all().stream()
                .map(d -> "- bookkaro://policies/" + d.name() + " - " + d.title() + " (" + d.source() + ")")
                .collect(Collectors.joining("\n", "# BookKaro policies\n\n", "\n"));
    }

    @McpResource(uri = "bookkaro://policies/{document}", name = "policy", title = "Policy document",
            description = "One full policy document in Markdown (built-in or uploaded by an admin).", mimeType = "text/markdown")
    public String policy(String document) {
        return documents.find(document).map(PolicyDocument::content)
                .orElseThrow(() -> BookKaroException.notFound("Policy", document));
    }

    @McpResource(uri = "bookkaro://cities", name = "cities", title = "Cities", description = "Cities BookKaro serves.",
            mimeType = "text/plain")
    public String cities() {
        return String.join("\n", catalog.cityNames());
    }

    // ================================================================== PROMPTS

    @McpPrompt(name = "plan-movie-night", title = "Plan a movie night",
            description = "Finds a movie and show for a group and prepares the booking.")
    public GetPromptResult planMovieNight(@McpArg(name = "city", description = "City", required = true) String city,
                                          @McpArg(name = "people", description = "How many people", required = true) String people,
                                          @McpArg(name = "mood", description = "e.g. funny, action, family") String mood,
                                          @McpArg(name = "date", description = "today, tomorrow, saturday...") String date) {
        String text = """
                Plan a movie night in %s for %s people, %s, mood: %s.
                1. Use search_movies and find_showtimes to suggest the 3 best options (cinema + time).
                2. Ask me which one I want.
                3. Then call hold_seats and show me the seats and the total.
                4. Call confirm_action ONLY after I say yes.""".formatted(city, people,
                date == null || date.isBlank() ? "today" : date, mood == null || mood.isBlank() ? "anything good" : mood);
        return new GetPromptResult("Plan a movie night", List.of(new PromptMessage(Role.USER, new TextContent(text))));
    }

    @McpPrompt(name = "explain-refund", title = "Explain my refund",
            description = "Explains what refund the user gets if they cancel a booking.")
    public GetPromptResult explainRefund(@McpArg(name = "bookingRef", description = "Booking reference, e.g. BK-...", required = true) String bookingRef) {
        String text = "Find booking " + bookingRef + " with my_bookings, read bookkaro://policies/cancellation-and-refunds, "
                + "then call request_cancellation to get the exact refund. Explain it simply. Do NOT confirm the cancellation.";
        return new GetPromptResult("Explain my refund", List.of(new PromptMessage(Role.USER, new TextContent(text))));
    }

    // ================================================================== who is calling?

    private BookKaroTools caller() {
        AuthenticatedUser user = currentUser();
        return tools.forMcp(user == null ? null : user.id());
    }

    private AuthenticatedUser requireUser() {
        AuthenticatedUser user = currentUser();
        if (user == null) throw BookKaroException.forbidden("Send Authorization: Bearer <token from POST /api/v1/auth/login>");
        return user;
    }

    /** The JWT filter already ran for this HTTP request; MCP calls run on the same request thread. */
    private static AuthenticatedUser currentUser() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getPrincipal() instanceof AuthenticatedUser user ? user : null;
    }
}
