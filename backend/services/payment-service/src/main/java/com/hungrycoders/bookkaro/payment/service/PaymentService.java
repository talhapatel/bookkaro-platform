package com.hungrycoders.bookkaro.payment.service;

import com.hungrycoders.bookkaro.payment.dto.PaymentView;
import com.hungrycoders.bookkaro.contracts.booking.BookingQueries;
import com.hungrycoders.bookkaro.contracts.booking.BookingQueries.PayableBooking;
import com.hungrycoders.bookkaro.common.error.BookKaroException;
import com.hungrycoders.bookkaro.common.error.ErrorCode;
import com.hungrycoders.bookkaro.common.event.EventPublisher;
import com.hungrycoders.bookkaro.contracts.payment.PaymentFailed;
import com.hungrycoders.bookkaro.contracts.payment.PaymentCommands;
import com.hungrycoders.bookkaro.contracts.payment.PaymentMethod;
import com.hungrycoders.bookkaro.contracts.payment.PaymentSucceeded;
import com.hungrycoders.bookkaro.payment.entity.Payment;
import com.hungrycoders.bookkaro.payment.repository.PaymentRepository;
import com.hungrycoders.bookkaro.payment.entity.PaymentStatus;
import com.hungrycoders.bookkaro.payment.gateway.PaymentGateway;
import com.hungrycoders.bookkaro.payment.gateway.PaymentGateway.CheckoutStart;
import com.hungrycoders.bookkaro.payment.gateway.PaymentGateway.ProviderStatus;
import com.hungrycoders.bookkaro.payment.gateway.PaymentGatewayRouter;
import com.hungrycoders.bookkaro.payment.gateway.razorpay.RazorpayGateway;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Charges a booking - through an instant gateway (mock) or a hosted checkout (Razorpay / Stripe test mode).
 *
 * <p>Important real-world rule: <b>never keep a database transaction open while calling a remote service</b>
 * (the gateway may take seconds, holding locks and a connection the whole time). So:
 * <ol>
 *   <li>TX 1: validate + insert payment INITIATED</li>
 *   <li>call the provider (no transaction)</li>
 *   <li>TX 2: instant gateway -> record SUCCEEDED/FAILED + publish the event via the outbox;
 *       hosted checkout -> store the provider's order/session id and return what the browser needs</li>
 * </ol>
 * A hosted payment is finished later by {@link #complete} - called from the verified browser callback,
 * a signed webhook, the "refresh" endpoint or the reconciliation job. {@link #complete} is idempotent, so it
 * does not matter which of them arrives first or how many times.
 */
@Service
public class PaymentService implements PaymentCommands {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);
    /** Reopen an unfinished hosted checkout instead of creating a second one within this window. */
    private static final Duration REUSE_CHECKOUT_WINDOW = Duration.ofMinutes(25);

    private final PaymentRepository payments;
    private final BookingQueries bookings;
    private final PaymentGatewayRouter router;
    private final EventPublisher events;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final MeterRegistry metrics;
    private final ObjectMapper json;

    PaymentService(PaymentRepository payments, BookingQueries bookings, PaymentGatewayRouter router,
                   EventPublisher events, TransactionTemplate tx, Clock clock, MeterRegistry metrics, ObjectMapper json) {
        this.payments = payments;
        this.bookings = bookings;
        this.router = router;
        this.events = events;
        this.tx = tx;
        this.clock = clock;
        this.metrics = metrics;
        this.json = json;
    }

    public List<PaymentGateway.PaymentOption> options() {
        return router.availableOptions();
    }

    public PaymentView pay(long userId, long bookingId, PaymentMethod method, String cardNumber, String upiId) {
        PaymentGateway gateway = router.gatewayFor(method);

        // ---- TX 1: validate and record the attempt (or reuse an unfinished hosted checkout)
        Payment payment = tx.execute(status -> {
            PayableBooking booking = bookings.findPayable(bookingId, userId)
                    .orElseThrow(() -> BookKaroException.notFound("Booking", bookingId));
            if (!booking.awaitingPayment()) {
                throw BookKaroException.conflict("Booking " + booking.bookingRef() + " is " + booking.status());
            }
            if (booking.holdExpiresAt().isBefore(clock.instant())) {
                throw new BookKaroException(ErrorCode.HOLD_EXPIRED, "Your seat hold has expired. Please select seats again.");
            }
            if (payments.existsByBookingIdAndStatus(bookingId, PaymentStatus.SUCCEEDED)) {
                throw BookKaroException.conflict("This booking is already paid");
            }
            var unfinished = payments.findFirstByBookingIdAndMethodAndStatusAndProviderOrderIdNotNullAndCreatedAtAfterOrderByCreatedAtDesc(
                    bookingId, method, PaymentStatus.INITIATED, clock.instant().minus(REUSE_CHECKOUT_WINDOW));
            return unfinished.orElseGet(() -> payments.save(new Payment(bookingId, userId, booking.amount(), method,
                    gateway.name(), mask(method, cardNumber, upiId))));
        });
        if (payment.isAwaitingCustomer()) {
            return PaymentView.from(payment, readParams(payment)); // reopen the same Razorpay order / Stripe page
        }
        String bookingRef = bookings.findPayable(bookingId, userId).map(PayableBooking::bookingRef).orElse("BK");

        // ---- remote call, outside any transaction
        CheckoutStart started;
        Timer.Sample gatewayTimer = Timer.start(metrics);
        try {
            started = router.start(gateway, new PaymentGateway.CheckoutRequest(payment.getId(), bookingId, bookingRef,
                    payment.getAmount(), method, cardNumber, upiId));
        } catch (BookKaroException unavailable) {
            started = new CheckoutStart.Completed(PaymentGateway.GatewayResult.declined(unavailable.getMessage()));
        } catch (RuntimeException gatewayError) {
            log.warn("Gateway {} error for booking {}: {}", gateway.name(), bookingId, gatewayError.toString());
            started = new CheckoutStart.Completed(PaymentGateway.GatewayResult.declined("Payment provider error, please retry"));
        }
        gatewayTimer.stop(metrics.timer("bookkaro.payment.gateway.latency", "gateway", gateway.name()));

        // ---- TX 2
        return switch (started) {
            case CheckoutStart.Completed(var result) -> tx.execute(status -> {
                Payment fresh = payments.findById(payment.getId()).orElseThrow();
                finish(fresh, result.success(), result.reference(), result.failureReason());
                return PaymentView.from(fresh);
            });
            case CheckoutStart.RequiresCustomerAction(var providerOrderId, var params) -> tx.execute(status -> {
                Payment fresh = payments.findById(payment.getId()).orElseThrow();
                fresh.awaitCustomer(providerOrderId, json.writeValueAsString(params));
                log.info("Payment {} waiting for customer at {} (order {})", fresh.getId(), gateway.name(), providerOrderId);
                return PaymentView.from(fresh, params);
            });
        };
    }

    /** {@link PaymentCommands}: the assistant's "Confirm & pay" button. Same code path as the checkout page. */
    @Override
    public PaymentOutcome payWithSandboxCard(long userId, long bookingId) {
        PaymentView view = pay(userId, bookingId, PaymentMethod.CARD, "4111111111111111", null);
        boolean ok = PaymentStatus.SUCCEEDED.name().equals(view.status());
        return new PaymentOutcome(view.id(), ok, view.amount(),
                ok ? "Payment successful" : "Payment failed: " + view.failureReason());
    }

    /** Razorpay Checkout handler -> POST .../razorpay/verify. Trust the browser ONLY after the signature check. */
    public PaymentView verifyRazorpay(long userId, long paymentId, String orderId, String razorpayPaymentId, String signature) {
        Payment payment = payments.findByIdAndUserId(paymentId, userId)
                .orElseThrow(() -> BookKaroException.notFound("Payment", paymentId));
        var razorpay = (RazorpayGateway) router.gatewayNamed("razorpay");
        if (!orderId.equals(payment.getProviderOrderId())
                || !razorpay.verifyPaymentSignature(payment.getProviderOrderId(), razorpayPaymentId, signature)) {
            log.warn("Invalid Razorpay signature for payment {}", paymentId);
            throw BookKaroException.badRequest("Payment verification failed");
        }
        return complete(paymentId, ProviderStatus.succeeded(razorpayPaymentId));
    }

    /** "I'm back from Stripe" / "check again": ask the provider directly. */
    public PaymentView refresh(long userId, long paymentId) {
        Payment payment = payments.findByIdAndUserId(paymentId, userId)
                .orElseThrow(() -> BookKaroException.notFound("Payment", paymentId));
        if (!payment.isAwaitingCustomer()) return PaymentView.from(payment);
        ProviderStatus status = router.fetchStatus(router.gatewayNamed(payment.getGateway()), payment.getProviderOrderId());
        return complete(paymentId, status);
    }

    /** Webhook entry point: find our payment by the provider's order/session id. */
    public void completeByProviderOrder(String providerOrderId, ProviderStatus status) {
        payments.findByProviderOrderId(providerOrderId)
                .ifPresentOrElse(p -> complete(p.getId(), status),
                        () -> log.info("Webhook for unknown provider order {} ignored", providerOrderId));
    }

    /**
     * Idempotent finish of a hosted payment. Row lock (optimistic @Version) + "only INITIATED can change"
     * means a webhook and the browser callback racing each other cannot both publish PaymentSucceeded.
     */
    public PaymentView complete(long paymentId, ProviderStatus status) {
        return tx.execute(txStatus -> {
            Payment payment = payments.findById(paymentId).orElseThrow(() -> BookKaroException.notFound("Payment", paymentId));
            if (payment.getStatus() == PaymentStatus.INITIATED && status.state() != ProviderStatus.State.PENDING) {
                finish(payment, status.state() == ProviderStatus.State.SUCCEEDED, status.providerReference(),
                        status.failureReason());
            }
            return PaymentView.from(payment, payment.isAwaitingCustomer() ? readParams(payment) : null);
        });
    }

    @Transactional(readOnly = true)
    public List<PaymentView> forBooking(long userId, long bookingId) {
        return payments.findByBookingIdAndUserIdOrderByCreatedAtDesc(bookingId, userId).stream()
                .map(p -> PaymentView.from(p, readParams(p))).toList();
    }

    /** Record the outcome + publish the event in the SAME transaction (outbox). */
    private void finish(Payment payment, boolean success, String reference, String failureReason) {
        if (success) {
            payment.succeeded(reference);
            events.publish(new PaymentSucceeded(UUID.randomUUID(), clock.instant(), payment.getId(), payment.getBookingId(),
                    payment.getUserId(), payment.getAmount(), payment.getMethod(), reference));
            log.info("Payment {} SUCCEEDED for booking {} ({})", payment.getId(), payment.getBookingId(), reference);
        } else {
            payment.failed(failureReason);
            events.publish(new PaymentFailed(UUID.randomUUID(), clock.instant(), payment.getId(), payment.getBookingId(),
                    payment.getUserId(), payment.getAmount(), failureReason));
            log.info("Payment {} FAILED for booking {}: {}", payment.getId(), payment.getBookingId(), failureReason);
        }
        metrics.counter("bookkaro.payments", "method", payment.getMethod().name(), "status", success ? "SUCCEEDED" : "FAILED")
                .increment();
    }

    private Map<String, Object> readParams(Payment payment) {
        if (payment.getCheckoutParams() == null) return null;
        return json.readValue(payment.getCheckoutParams(), new TypeReference<Map<String, Object>>() { });
    }

    private static String mask(PaymentMethod method, String card, String upi) {
        return switch (method) {
            case UPI -> upi == null ? null : upi.trim().toLowerCase();
            case CARD -> {
                String digits = card == null ? "" : card.replaceAll("\\D", "");
                yield digits.length() < 4 ? "CARD" : "CARD **** " + digits.substring(digits.length() - 4);
            }
            case RAZORPAY -> "Razorpay Checkout";
            case STRIPE -> "Stripe Checkout";
        };
    }
}
