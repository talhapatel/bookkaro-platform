package com.hungrycoders.bookkaro.notification.event;

import com.hungrycoders.bookkaro.notification.service.NotificationDispatcher;
import com.hungrycoders.bookkaro.contracts.booking.BookingCancelled;
import com.hungrycoders.bookkaro.contracts.booking.BookingConfirmed;
import com.hungrycoders.bookkaro.contracts.booking.BookingExpired;
import com.hungrycoders.bookkaro.common.event.ProcessedEventStore;
import com.hungrycoders.bookkaro.contracts.identity.UserRegistered;
import com.hungrycoders.bookkaro.contracts.payment.PaymentFailed;
import com.hungrycoders.bookkaro.contracts.payment.PaymentRefunded;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.format.DateTimeFormatter;
import java.util.UUID;
import com.hungrycoders.bookkaro.contracts.assistant.PolicyEmbeddingFinished;

/**
 * Turns integration events into human messages. Every handler is idempotent: a duplicate event
 * must not send the customer two e-tickets.
 */
@Component
class NotificationEventHandlers {

    private static final DateTimeFormatter SHOW_TIME = DateTimeFormatter.ofPattern("EEE d MMM, h:mm a");

    private final NotificationDispatcher dispatcher;
    private final ProcessedEventStore processed;

    NotificationEventHandlers(NotificationDispatcher dispatcher, ProcessedEventStore processed) {
        this.dispatcher = dispatcher;
        this.processed = processed;
    }

    @EventListener
    @Transactional
    public void on(UserRegistered e) {
        if (firstTime(e.eventId(), "welcome")) {
            dispatcher.send(e.userId(), "WELCOME", "Welcome to BookKaro, " + e.name() + "!",
                    "Your account is ready. Use code FIRST50 for 50% off your first booking.");
        }
    }

    @EventListener
    @Transactional
    public void on(BookingConfirmed e) {
        if (firstTime(e.eventId(), "booking-confirmed")) {
            dispatcher.send(e.userId(), "BOOKING_CONFIRMED", "Booking confirmed - " + e.bookingRef(),
                    "%s at %s on %s. Seats: %s. Amount paid: Rs %s. Show this booking id at the entrance."
                            .formatted(e.movieTitle(), e.venueName(), SHOW_TIME.format(e.showTime()),
                                    String.join(", ", e.seats()), e.totalAmount()));
        }
    }

    @EventListener
    @Transactional
    public void on(BookingCancelled e) {
        if (firstTime(e.eventId(), "booking-cancelled")) {
            String refund = e.wasPaid() && e.refundAmount() != null && e.refundAmount().signum() > 0
                    ? " A refund of Rs " + e.refundAmount() + " will reach you in 5-7 working days."
                    : "";
            dispatcher.send(e.userId(), "BOOKING_CANCELLED", "Booking " + e.bookingRef() + " cancelled",
                    e.reason() + "." + refund);
        }
    }

    @EventListener
    @Transactional
    public void on(BookingExpired e) {
        if (firstTime(e.eventId(), "booking-expired")) {
            dispatcher.send(e.userId(), "BOOKING_EXPIRED", "Seat hold expired - " + e.bookingRef(),
                    "We released your seats because payment wasn't completed in time. You can book again anytime.");
        }
    }

    @EventListener
    @Transactional
    public void on(PaymentFailed e) {
        if (firstTime(e.eventId(), "payment-failed")) {
            dispatcher.send(e.userId(), "PAYMENT_FAILED", "Payment failed",
                    e.reason() + ". Your seats are still held for a few minutes - try another payment method.");
        }
    }

    @EventListener
    @Transactional
    public void on(PaymentRefunded e) {
        if (firstTime(e.eventId(), "payment-refunded")) {
            dispatcher.send(e.userId(), "REFUND_ISSUED", "Refund issued: Rs " + e.amount(),
                    "We have refunded Rs " + e.amount() + " to your original payment method.");
        }
    }

    @EventListener
    @Transactional
    public void on(PolicyEmbeddingFinished event) {
        if (firstTime(event.eventId(), "policy-embedding")) {
            dispatcher.send(event.userId(), "POLICY_EMBEDDING", event.succeeded() ? "Policy embedded" : "Policy embedding failed",
                    event.documentName() + (event.succeeded() ? " is ready for vector search." : " needs attention in AI & RAG."));
        }
    }

    private boolean firstTime(UUID eventId, String handler) {
        return processed.firstTime(eventId, "notification." + handler);
    }
}
