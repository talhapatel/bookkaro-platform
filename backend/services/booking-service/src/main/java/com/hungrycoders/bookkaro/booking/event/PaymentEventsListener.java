package com.hungrycoders.bookkaro.booking.event;

import com.hungrycoders.bookkaro.booking.service.BookingService;
import com.hungrycoders.bookkaro.common.event.ProcessedEventStore;
import com.hungrycoders.bookkaro.contracts.payment.PaymentFailed;
import com.hungrycoders.bookkaro.contracts.payment.PaymentSucceeded;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Saga participant: booking-service listens to payment-service's outcome events (Kafka topic payment-events). */
@Component
class PaymentEventsListener {

    private static final Logger log = LoggerFactory.getLogger(PaymentEventsListener.class);

    private final BookingService bookings;
    private final ProcessedEventStore processed;

    PaymentEventsListener(BookingService bookings, ProcessedEventStore processed) {
        this.bookings = bookings;
        this.processed = processed;
    }

    @EventListener
    @Transactional
    public void on(PaymentSucceeded event) {
        if (!processed.firstTime(event.eventId(), "booking.payment-succeeded")) return;
        bookings.confirmPaid(event.bookingId(), event.paymentId());
    }

    /**
     * A declined card does NOT cancel the booking: the seats stay held until the timer ends,
     * so the customer can retry with UPI (exactly how real ticketing apps behave).
     */
    @EventListener
    public void on(PaymentFailed event) {
        log.info("Payment {} failed for booking {}: {} (hold kept for retry)", event.paymentId(), event.bookingId(),
                event.reason());
    }
}
