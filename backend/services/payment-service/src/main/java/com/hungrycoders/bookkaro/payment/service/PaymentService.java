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
import org.springframework.jdbc.core.simple.JdbcClient;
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
 * Charges a booking through an instant provider or a hosted checkout (Razorpay, Stripe).
 *
 * <p>The provider call happens outside any transaction:
 * <ol>
 *   <li>tx 1: validate and insert the payment as INITIATED</li>
 *   <li>call the provider</li>
 *   <li>tx 2: instant provider - record the result and publish via the outbox;
 *       hosted checkout - store the provider's order/session id</li>
 * </ol>
 * Hosted payments are completed by {@link #complete}, from the browser callback, a webhook, the refresh
 * endpoint or the reconciliation job. It is idempotent, so the order and number of calls do not matter.
 */
@Service
public class PaymentService implements PaymentCommands {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);
    /** An unfinished hosted checkout within this window is reused instead of creating a new one. */
    private static final Duration REUSE_CHECKOUT_WINDOW = Duration.ofMinutes(25);

    private final PaymentRepository payments;
    private final BookingQueries bookings;
    private final PaymentGatewayRouter router;
    private final EventPublisher events;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final MeterRegistry metrics;
    private final ObjectMapper json;
    private final JdbcClient db;

    PaymentService(PaymentRepository payments, BookingQueries bookings, PaymentGatewayRouter router,
                   EventPublisher events, TransactionTemplate tx, Clock clock, MeterRegistry metrics, ObjectMapper json,
                   JdbcClient db) {
        this.payments = payments;
        this.bookings = bookings;
        this.router = router;
        this.events = events;
        this.tx = tx;
        this.clock = clock;
        this.metrics = metrics;
        this.json = json;
        this.db = db;
    }

    public List<PaymentGateway.PaymentOption> options() {
        return router.availableOptions();
    }

    public PaymentView pay(long userId, long bookingId, PaymentMethod method, String cardNumber, String upiId) {
        PaymentGateway gateway = router.gatewayFor(method);

        PayableBooking booking = bookings.findPayable(bookingId, userId)
                .orElseThrow(() -> BookKaroException.notFound("Booking", bookingId));
        // Reserve one active attempt per booking, including while the provider call is in flight.
        Attempt attempt = tx.execute(status -> {
            db.sql("select pg_advisory_xact_lock(:booking)").param("booking", bookingId)
                    .query((row, index) -> true).single();
            if (!booking.awaitingPayment()) {
                throw BookKaroException.conflict("Booking " + booking.bookingRef() + " is " + booking.status());
            }
            if (booking.holdExpiresAt().isBefore(clock.instant())) {
                throw new BookKaroException(ErrorCode.HOLD_EXPIRED, "Your seat hold has expired. Please select seats again.");
            }
            if (payments.existsByBookingIdAndStatus(bookingId, PaymentStatus.SUCCEEDED)) {
                throw BookKaroException.conflict("This booking is already paid");
            }
            var unfinished = payments.findFirstByBookingIdAndStatus(bookingId, PaymentStatus.INITIATED);
            return unfinished.map(payment -> new Attempt(payment, false)).orElseGet(() ->
                    new Attempt(payments.save(new Payment(bookingId, userId, booking.amount(), method,
                            gateway.name(), mask(method, cardNumber, upiId))), true));
        });
        Payment payment = attempt.payment();
        if (!attempt.created()) {
            boolean canReopen = payment.getMethod() == method && payment.isAwaitingCustomer()
                    && payment.getCreatedAt().isAfter(clock.instant().minus(REUSE_CHECKOUT_WINDOW));
            return canReopen ? PaymentView.from(payment, readParams(payment)) : PaymentView.from(payment);
        }

        // provider call, outside a transaction
        CheckoutStart started;
        Timer.Sample gatewayTimer = Timer.start(metrics);
        try {
            started = router.start(gateway, new PaymentGateway.CheckoutRequest(payment.getId(), bookingId, booking.bookingRef(),
                    payment.getAmount(), method, cardNumber, upiId));
        } catch (BookKaroException unavailable) {
            if (method.isHostedCheckout() && unavailable.code().status().is5xxServerError()) {
                return PaymentView.from(payment);
            }
            started = new CheckoutStart.Completed(PaymentGateway.GatewayResult.declined(unavailable.getMessage()));
        } catch (RuntimeException gatewayError) {
            log.warn("Gateway {} error for booking {}: {}", gateway.name(), bookingId, gatewayError.toString());
            if (method.isHostedCheckout()) return PaymentView.from(payment);
            started = new CheckoutStart.Completed(PaymentGateway.GatewayResult.declined("Payment provider error, please retry"));
        } finally {
            gatewayTimer.stop(metrics.timer("bookkaro.payment.gateway.latency", "gateway", gateway.name()));
        }

        // tx 2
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

    private record Attempt(Payment payment, boolean created) {}

    /** Used by the assistant's confirm-and-pay action; same path as the checkout page. */
    @Override
    public PaymentOutcome payWithSandboxCard(long userId, long bookingId) {
        PaymentView view = pay(userId, bookingId, PaymentMethod.CARD, "4111111111111111", null);
        if (PaymentStatus.INITIATED.name().equals(view.status())) {
            throw new BookKaroException(ErrorCode.DEPENDENCY_UNAVAILABLE, "A payment attempt is still pending.");
        }
        boolean ok = PaymentStatus.SUCCEEDED.name().equals(view.status());
        return new PaymentOutcome(view.id(), ok, view.amount(),
                ok ? "Payment successful" : "Payment failed: " + view.failureReason());
    }

    /** Razorpay checkout callback; trusted only after signature verification. */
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

    /** Polls the provider for the current status. */
    public PaymentView refresh(long userId, long paymentId) {
        Payment payment = payments.findByIdAndUserId(paymentId, userId)
                .orElseThrow(() -> BookKaroException.notFound("Payment", paymentId));
        if (!payment.isAwaitingCustomer()) return PaymentView.from(payment);
        ProviderStatus status = router.fetchStatus(router.gatewayNamed(payment.getGateway()), payment.getProviderOrderId());
        return complete(paymentId, status);
    }

    /** Webhook entry point: looks the payment up by the provider's order/session id. */
    public void completeByProviderOrder(String providerOrderId, ProviderStatus status) {
        payments.findByProviderOrderId(providerOrderId)
                .ifPresentOrElse(p -> complete(p.getId(), status),
                        () -> log.info("Webhook for unknown provider order {} ignored", providerOrderId));
    }

    /**
     * Completes a hosted payment idempotently. Optimistic locking plus the INITIATED-only transition ensure
     * that a webhook and the browser callback cannot both publish PaymentSucceeded.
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

    /** Records the outcome and publishes the event in the same transaction (outbox). */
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
