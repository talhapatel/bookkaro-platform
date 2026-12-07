package com.hungrycoders.bookkaro.payment.event;

import com.hungrycoders.bookkaro.contracts.booking.BookingCancelled;
import com.hungrycoders.bookkaro.contracts.booking.BookingConfirmationFailed;
import com.hungrycoders.bookkaro.common.event.EventPublisher;
import com.hungrycoders.bookkaro.common.event.ProcessedEventStore;
import com.hungrycoders.bookkaro.contracts.payment.PaymentRefunded;
import com.hungrycoders.bookkaro.payment.entity.Payment;
import com.hungrycoders.bookkaro.payment.repository.PaymentRepository;
import com.hungrycoders.bookkaro.payment.entity.PaymentStatus;
import com.hungrycoders.bookkaro.payment.gateway.PaymentGatewayRouter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.UUID;

/**
 * Saga <b>compensation</b> steps owned by payment:
 * <ul>
 *   <li>BookingCancelled (paid) -> refund what the refund policy allowed</li>
 *   <li>BookingConfirmationFailed -> refund the full payment (we took money but could not give seats)</li>
 * </ul>
 * Simplification for learning: the (mock, fast) refund call runs inside the listener transaction.
 * A production system would record a "refund requested" row and process it asynchronously.
 */
@Component
class RefundListener {

    private static final Logger log = LoggerFactory.getLogger(RefundListener.class);

    private final PaymentRepository payments;
    private final PaymentGatewayRouter router;
    private final EventPublisher events;
    private final ProcessedEventStore processed;
    private final Clock clock;

    RefundListener(PaymentRepository payments, PaymentGatewayRouter router, EventPublisher events,
                   ProcessedEventStore processed, Clock clock) {
        this.payments = payments;
        this.router = router;
        this.events = events;
        this.processed = processed;
        this.clock = clock;
    }

    @EventListener
    @Transactional
    public void on(BookingCancelled event) {
        if (!processed.firstTime(event.eventId(), "payment.booking-cancelled")) return;
        if (!event.wasPaid() || event.refundAmount() == null || event.refundAmount().signum() <= 0) return;
        payments.findFirstByBookingIdAndStatus(event.bookingId(), PaymentStatus.SUCCEEDED)
                .ifPresent(payment -> refund(payment, event.refundAmount(), event.reason()));
    }

    @EventListener
    @Transactional
    public void on(BookingConfirmationFailed event) {
        if (!processed.firstTime(event.eventId(), "payment.confirmation-failed")) return;
        payments.findById(event.paymentId())
                .filter(p -> p.getStatus() == PaymentStatus.SUCCEEDED)
                .ifPresent(payment -> refund(payment, payment.getAmount(), event.reason()));
    }

    private void refund(Payment payment, BigDecimal amount, String reason) {
        var gateway = router.gatewayNamed(payment.getGateway());   // refund where the money was taken
        var result = router.refund(gateway, payment.getProviderReference(), amount);
        if (!result.success()) throw new IllegalStateException("Refund failed: " + result.failureReason()); // the event is redelivered -> retry
        payment.refunded(amount);
        events.publish(new PaymentRefunded(UUID.randomUUID(), clock.instant(), payment.getId(), payment.getBookingId(),
                payment.getUserId(), amount, reason));
        log.info("Refunded Rs {} for booking {} ({})", amount, payment.getBookingId(), reason);
    }
}
