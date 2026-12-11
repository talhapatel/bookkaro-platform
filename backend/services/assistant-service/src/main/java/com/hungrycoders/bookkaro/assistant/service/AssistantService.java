package com.hungrycoders.bookkaro.assistant.service;

import com.hungrycoders.bookkaro.assistant.config.AssistantProperties;
import com.hungrycoders.bookkaro.assistant.dto.AssistantReply;
import com.hungrycoders.bookkaro.assistant.dto.AssistantReply.ActionCard;
import com.hungrycoders.bookkaro.assistant.rag.PolicyKnowledgeBase;
import com.hungrycoders.bookkaro.assistant.rag.RetrievedChunk;
import com.hungrycoders.bookkaro.assistant.repository.PendingActionStore;
import com.hungrycoders.bookkaro.assistant.service.ActionService.ActionResult;
import com.hungrycoders.bookkaro.assistant.tools.BookKaroTools.ShowOption;
import com.hungrycoders.bookkaro.assistant.tools.ToolFindings;
import com.hungrycoders.bookkaro.common.error.BookKaroException;
import com.hungrycoders.bookkaro.common.ratelimit.RateLimiter;
import com.hungrycoders.bookkaro.common.security.AuthenticatedUser;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The chat assistant. For each message:
 * <ol>
 *   <li>check the message and the per-user rate limit</li>
 *   <li>a plain "yes" / "no" to an open confirmation card runs it directly (no AI)</li>
 *   <li>find the policy sections that match the question (RAG)</li>
 *   <li>ask the AI ({@link ChatAgent}); if it fails, try one smaller model</li>
 *   <li>if no model answers, say so clearly</li>
 * </ol>
 */
@Service
public class AssistantService {

    private static final Logger log = LoggerFactory.getLogger(AssistantService.class);

    static final String AI_OFF = "The AI assistant isn't set up on this server yet. "
            + "You can still pick a movie and your seats from the home page.";
    static final String AI_UNAVAILABLE = "Sorry, the AI assistant isn't responding right now. "
            + "Please try again in a minute, or pick a movie and your seats from the home page.";

    private final ChatAgent agent;
    private final PolicyKnowledgeBase knowledgeBase;
    private final PendingActionStore pendingActions;
    private final ActionService actionService;
    private final ChatMemory memory;
    private final ChatContextStore contexts;
    private final CircuitBreakerRegistry breakers;   // one breaker per model
    private final RateLimiter rateLimiter;
    private final AiDiagnostics diagnostics;
    private final AiModelService models;
    private final AssistantProperties props;
    private final MeterRegistry metrics;

    AssistantService(ChatAgent agent, PolicyKnowledgeBase knowledgeBase, PendingActionStore pendingActions,
                     ActionService actionService, ChatMemory memory, ChatContextStore contexts,
                     CircuitBreakerRegistry breakers, RateLimiter rateLimiter, AiDiagnostics diagnostics,
                     AiModelService models, AssistantProperties props, MeterRegistry metrics) {
        this.agent = agent;
        this.knowledgeBase = knowledgeBase;
        this.pendingActions = pendingActions;
        this.actionService = actionService;
        this.memory = memory;
        this.contexts = contexts;
        this.breakers = breakers;
        this.rateLimiter = rateLimiter;
        this.diagnostics = diagnostics;
        this.models = models;
        this.props = props;
        this.metrics = metrics;
    }

    public AssistantReply chat(AuthenticatedUser user, String conversationId, String message, String city) {
        return chat(user, conversationId, message, city, null);
    }

    /** @param model model chosen in the chat's model picker; null for the default */
    public AssistantReply chat(AuthenticatedUser user, String conversationId, String message, String city, String model) {
        Timer.Sample sample = Timer.start(metrics);
        String chosenModel = models.resolve(model);
        AssistantReply reply = answer(user, conversationId, message, city, chosenModel);
        sample.stop(metrics.timer("bookkaro.assistant.latency", "mode", reply.mode(),
                "model", chosenModel == null ? "none" : chosenModel));
        return reply;
    }

    private AssistantReply answer(AuthenticatedUser user, String conversationId, String message, String city,
                                  String model) {
        String question = checkedQuestion(message);
        rateLimiter.check("chat:" + user.id(), props.requestsPerMinute());
        String conversation = conversationId == null || conversationId.isBlank()
                ? UUID.randomUUID().toString() : conversationId;
        String memoryKey = user.id() + ":" + conversation;

        AssistantReply confirmation = answerOpenConfirmation(user, conversation, memoryKey, question);
        if (confirmation != null) return confirmation;

        if (!agent.isAvailable()) return AssistantReply.text(conversation, AI_OFF, "off", List.of());

        List<RetrievedChunk> policies = relevant(knowledgeBase.search(question, 3));
        List<String> sources = policies.stream().map(p -> p.chunk().citation()).distinct().toList();
        ToolFindings findings = new ToolFindings();

        for (String attempt : modelsToTry(model)) {
            try {
                String answer = breakers.circuitBreaker("llm:" + attempt)
                        .executeCallable(() -> agent.ask(user, city, question, policies, memoryKey, findings, attempt));
                rememberShows(memoryKey, findings.shows());
                return aiReply(conversation, answer, sources, findings, attempt);
            } catch (Exception failure) {
                log.warn("Model {} failed: {}", attempt, failure.toString());
                if (!(failure instanceof CallNotPermittedException)) diagnostics.recordFailure(failure);
                if (!findings.actions().isEmpty()) {
                    // the model already held seats before failing: still show the confirm card
                    return aiReply(conversation, "I held the seats below. Please confirm to pay.", List.of(), findings, attempt);
                }
            }
        }
        return AssistantReply.text(conversation, AI_UNAVAILABLE, "ai", List.of("error:ai-unavailable"));
    }

    private String checkedQuestion(String message) {
        String question = message == null ? "" : message.strip();
        if (question.isEmpty() || question.length() > props.maxMessageLength()) {
            throw BookKaroException.badRequest("Message must be 1-" + props.maxMessageLength() + " characters");
        }
        return question;
    }

    /** The chosen model, then one smaller model as a retry. */
    private List<String> modelsToTry(String model) {
        return models.smallerModelThan(model).map(smaller -> List.of(model, smaller)).orElse(List.of(model));
    }

    private AssistantReply aiReply(String conversation, String answer, List<String> sources, ToolFindings findings,
                                   String model) {
        List<String> used = new ArrayList<>(findings.toolsUsed());
        used.addFirst("model:" + model);
        used.forEach(tool -> metrics.counter("bookkaro.assistant.tool.calls", "tool", tool).increment());
        List<ActionCard> cards = findings.actions().stream().map(ActionCard::from).toList();
        return new AssistantReply(conversation, answer, "ai", sources, findings.shows(), cards, used);
    }

    /** A plain "yes" or "no" while a confirmation card is open runs it directly. Returns null otherwise. */
    private AssistantReply answerOpenConfirmation(AuthenticatedUser user, String conversation, String memoryKey,
                                                  String question) {
        ConfirmationIntent intent = ConfirmationIntent.of(question);
        if (intent == ConfirmationIntent.NONE) return null;
        var open = pendingActions.latestPending(memoryKey);
        if (open.isEmpty()) return null;

        memory.add(memoryKey, new UserMessage(question));
        try {
            ActionResult result = intent == ConfirmationIntent.YES
                    ? actionService.confirm(user.id(), open.get().id())
                    : actionService.reject(user.id(), open.get().id());
            String tool = intent == ConfirmationIntent.YES ? "confirmAction" : "rejectAction";
            return AssistantReply.text(conversation, result.message(), "action", List.of(tool));
        } catch (BookKaroException e) {
            return AssistantReply.text(conversation, e.getMessage(), "action", List.of());
        }
    }

    /** Saves the listed shows so the next message can say "the second one". */
    private void rememberShows(String memoryKey, List<ShowOption> shows) {
        if (shows.isEmpty()) return;
        contexts.saveListedShows(memoryKey, shows.stream()
                .map(s -> new ChatContextStore.ListedShow(s.showId(), s.movie() + " - " + s.venue() + ", " + s.startsAt()))
                .toList());
    }

    /** At most 2 policy sections, each scoring at least half of the best one. */
    static List<RetrievedChunk> relevant(List<RetrievedChunk> found) {
        if (found.isEmpty()) return found;
        double best = found.getFirst().score();
        return found.stream().filter(r -> r.score() >= best * 0.5).limit(2).toList();
    }

    public ActionResult confirmAction(AuthenticatedUser user, UUID actionId) {
        return actionService.confirm(user.id(), actionId);
    }

    public ActionResult rejectAction(AuthenticatedUser user, UUID actionId) {
        return actionService.reject(user.id(), actionId);
    }

    public void forget(AuthenticatedUser user, String conversationId) {
        memory.clear(user.id() + ":" + conversationId);
    }

    public Status status() {
        return new Status(diagnostics.report(), knowledgeBase.strategyName(),
                List.of("searchMovies", "findShowtimes", "checkSeatAvailability", "myBookings", "holdSeats",
                        "requestCancellation"),
                "/api/v1/mcp", models.smallerModelThan(models.defaultModel()).orElse(null), props.timeout().toSeconds());
    }

    public record Status(AiDiagnostics.Report ai, String ragStrategy, List<String> chatTools, String mcpEndpoint,
                         String fallbackModel, long timeoutSeconds) {
    }
}
