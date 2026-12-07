package com.hungrycoders.bookkaro.assistant.service;

import com.hungrycoders.bookkaro.assistant.entity.PendingAction;
import com.hungrycoders.bookkaro.assistant.repository.PendingActionStore;
import com.hungrycoders.bookkaro.assistant.entity.PendingAction.Status;
import com.hungrycoders.bookkaro.assistant.entity.PendingAction.Type;
import com.hungrycoders.bookkaro.contracts.booking.BookingCommands;
import com.hungrycoders.bookkaro.contracts.booking.BookingQueries;
import com.hungrycoders.bookkaro.common.error.BookKaroException;
import com.hungrycoders.bookkaro.contracts.payment.PaymentCommands;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Executes what the AI prepared, but ONLY after the customer said yes.
 *
 * <pre>
 *   AI tool  ── prepares ──►  PendingAction (PENDING)  ──► UI shows a "Confirm" card
 *   customer ── confirms ──►  ActionService.confirm()  ──► payment / cancellation (plain Java, no LLM)
 * </pre>
 * Why: an LLM can misunderstand, hallucinate or be tricked by prompt injection. Letting it PROPOSE but
 * not EXECUTE gives us the convenience of a chatbot with the safety of a button click ("human in the loop").
 */
@Service
public class ActionService {

    private static final Logger log = LoggerFactory.getLogger(ActionService.class);
    private static final Duration WAIT_FOR_CONFIRMATION = Duration.ofSeconds(6);

    private final PendingActionStore actions;
    private final BookingCommands bookingCommands;
    private final BookingQueries bookingQueries;
    private final PaymentCommands paymentCommands;
    private final ChatMemory memory;
    private final Clock clock;
    private final MeterRegistry metrics;

    ActionService(PendingActionStore actions, BookingCommands bookingCommands, BookingQueries bookingQueries,
                  PaymentCommands paymentCommands, ChatMemory memory,
                  Clock clock, MeterRegistry metrics) {
        this.actions = actions;
        this.bookingCommands = bookingCommands;
        this.bookingQueries = bookingQueries;
        this.paymentCommands = paymentCommands;
        this.memory = memory;
        this.clock = clock;
        this.metrics = metrics;
    }

    public ActionResult confirm(long userId, UUID actionId) {
        PendingAction action = open(userId, actionId);
        // Compare-and-set: a double click runs the payment once, the second click gets a polite answer.
        if (!actions.transition(action.id(), Status.PENDING, Status.RUNNING, null)) {
            return ActionResult.of(action, "This request is already being handled.");
        }
        ActionResult result;
        try {
            result = switch (action.type()) {
                case PAY_BOOKING -> pay(action);
                case CANCEL_BOOKING -> cancel(action);
            };
        } catch (BookKaroException e) {
            result = new ActionResult(action.id(), Status.FAILED, e.getMessage(), action.bookingId(), null);
        }
        actions.transition(action.id(), Status.RUNNING, result.status(), result.message());
        rememberInConversation(action, result.message());
        metrics.counter("bookkaro.assistant.actions", "type", action.type().name(), "outcome", result.status().name())
                .increment();
        return result;
    }

    public ActionResult reject(long userId, UUID actionId) {
        PendingAction action = open(userId, actionId);
        if (!actions.transition(action.id(), Status.PENDING, Status.REJECTED, null)) {
            return ActionResult.of(action, "This request is already being handled.");
        }
        String message = "OK, your booking stays as it is.";
        if (action.type() == Type.PAY_BOOKING) {
            bookingCommands.cancel(action.userId(), action.bookingId()); // give the held seats back right away
            message = "OK, I released the seats. Nothing was charged.";
        }
        rememberInConversation(action, message);
        return new ActionResult(action.id(), Status.REJECTED, message, action.bookingId(), null);
    }

    private ActionResult pay(PendingAction action) {
        var payment = paymentCommands.payWithSandboxCard(action.userId(), action.bookingId());
        if (!payment.succeeded()) {
            return new ActionResult(action.id(), Status.FAILED, payment.message()
                    + ". Your seats are still on hold - you can try another method on the checkout page.",
                    action.bookingId(), "PENDING_PAYMENT");
        }
        // Payment -> PaymentSucceeded event -> booking-service confirms (the saga, over Kafka). Usually < 1 second.
        String status = waitForBookingStatus(action);
        String ref = bookingQueries.findPayable(action.bookingId(), action.userId())
                .map(BookingQueries.PayableBooking::bookingRef).orElse("");
        String message = "CONFIRMED".equals(status)
                ? "Booked! " + ref + " is confirmed and paid (Rs " + payment.amount() + "). Your e-ticket is in My bookings."
                : "Payment received (Rs " + payment.amount() + "). Booking " + ref
                + " is being confirmed - check My bookings in a moment.";
        return new ActionResult(action.id(), Status.DONE, message, action.bookingId(), status);
    }

    private ActionResult cancel(PendingAction action) {
        var cancelled = bookingCommands.cancel(action.userId(), action.bookingId());
        String refund = cancelled.refundAmount() == null || cancelled.refundAmount().signum() == 0
                ? "No refund is due." : "Rs " + cancelled.refundAmount() + " will be refunded to your original payment method.";
        return new ActionResult(action.id(), Status.DONE, "Cancelled " + cancelled.bookingRef() + ". " + refund,
                action.bookingId(), "CANCELLED");
    }

    private PendingAction open(long userId, UUID actionId) {
        PendingAction action = actions.findOwned(actionId, userId)
                .orElseThrow(() -> BookKaroException.notFound("Action", actionId));
        if (action.status() == Status.PENDING && action.isExpired(clock.instant())) {
            actions.transition(action.id(), Status.PENDING, Status.EXPIRED, "Expired");
            throw BookKaroException.conflict("This request has expired. Ask the assistant again.");
        }
        return action;
    }

    private String waitForBookingStatus(PendingAction action) {
        Instant deadline = clock.instant().plus(WAIT_FOR_CONFIRMATION);
        String status = null;
        while (clock.instant().isBefore(deadline)) {
            status = bookingQueries.findPayable(action.bookingId(), action.userId())
                    .map(BookingQueries.PayableBooking::status).orElse(null);
            if (!"PENDING_PAYMENT".equals(status)) return status;
            try {
                Thread.sleep(250);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return status;
            }
        }
        return status;
    }

    /** So the model knows what happened if the customer keeps chatting ("did my booking go through?"). */
    private void rememberInConversation(PendingAction action, String message) {
        try {
            memory.add(action.conversationKey(), new AssistantMessage(message));
        } catch (RuntimeException e) {
            log.debug("Could not add action result to chat memory: {}", e.toString());
        }
    }

    /** What the UI shows after the click. */
    public record ActionResult(UUID actionId, Status status, String message, long bookingId, String bookingStatus) {
        static ActionResult of(PendingAction action, String message) {
            return new ActionResult(action.id(), action.status(), message, action.bookingId(), null);
        }
    }
}
