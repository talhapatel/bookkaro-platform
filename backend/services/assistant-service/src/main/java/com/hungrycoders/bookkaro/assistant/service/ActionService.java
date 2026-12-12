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
 * Executes actions prepared by the assistant once the user has confirmed them.
 *
 * <p>Tools only create a {@link PendingAction}; payments and cancellations run here, in plain Java, after the
 * user clicks Confirm. This keeps a misinterpreting or prompt-injected model from moving money.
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
        // compare-and-set, so a double click executes once
        if (!actions.transition(action.id(), Status.PENDING, Status.RUNNING, null)) {
            return recover(actions.findOwned(actionId, userId).orElse(action));
        }
        ActionResult result;
        try {
            result = switch (action.type()) {
                case PAY_BOOKING -> pay(action);
                case CANCEL_BOOKING -> cancel(action);
            };
        } catch (BookKaroException e) {
            if (e.code().status().is5xxServerError()) {
                return reconcile(action);
            }
            result = new ActionResult(action.id(), Status.FAILED, e.getMessage(), action.bookingId(), null);
        }
        return finish(action, result);
    }

    private ActionResult recover(PendingAction action) {
        if (action.status() == Status.RUNNING) return reconcile(action);
        return ActionResult.of(action, action.result() == null ? "This request is already being handled." : action.result());
    }

    // A lost response leaves the outcome uncertain. Read booking state without repeating the charge or cancellation.
    private ActionResult reconcile(PendingAction action) {
        try {
            var booking = bookingQueries.findPayable(action.bookingId(), action.userId());
            String expected = action.type() == Type.PAY_BOOKING ? "CONFIRMED" : "CANCELLED";
            if (booking.isPresent() && expected.equals(booking.get().status())) {
                String message = "Booking " + booking.get().bookingRef()
                        + (action.type() == Type.PAY_BOOKING ? " is confirmed." : " is cancelled. Check My bookings for details.");
                return finish(action, new ActionResult(action.id(), Status.DONE, message, action.bookingId(), expected));
            }
        } catch (BookKaroException failure) {
            log.debug("Could not reconcile assistant action {}: {}", action.id(), failure.code());
        }
        return new ActionResult(action.id(), Status.RUNNING,
                "The outcome is still being checked. Check My bookings or try this confirmation again.",
                action.bookingId(), null);
    }

    private ActionResult finish(PendingAction action, ActionResult result) {
        if (actions.transition(action.id(), Status.RUNNING, result.status(), result.message())) {
            rememberInConversation(action, result.message());
            metrics.counter("bookkaro.assistant.actions", "type", action.type().name(), "outcome", result.status().name())
                    .increment();
        }
        return result;
    }

    public ActionResult reject(long userId, UUID actionId) {
        PendingAction action = open(userId, actionId);
        if (!actions.transition(action.id(), Status.PENDING, Status.REJECTED, null)) {
            return ActionResult.of(action, "This request is already being handled.");
        }
        String message = "OK, your booking stays as it is.";
        if (action.type() == Type.PAY_BOOKING) {
            bookingCommands.cancel(action.userId(), action.bookingId()); // release the held seats immediately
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
        // booking-service confirms asynchronously on PaymentSucceeded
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

    /** Stored in chat memory so the model knows the outcome in later turns. */
    private void rememberInConversation(PendingAction action, String message) {
        try {
            memory.add(action.conversationKey(), new AssistantMessage(message));
        } catch (RuntimeException e) {
            log.debug("Could not add action result to chat memory: {}", e.toString());
        }
    }

    /** Result shown in the UI. */
    public record ActionResult(UUID actionId, Status status, String message, long bookingId, String bookingStatus) {
        static ActionResult of(PendingAction action, String message) {
            return new ActionResult(action.id(), action.status(), message, action.bookingId(), null);
        }
    }
}
