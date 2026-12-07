package com.hungrycoders.bookkaro.payment.scheduler;

import com.hungrycoders.bookkaro.payment.service.PaymentService;
import com.hungrycoders.bookkaro.common.cluster.ClusterLock;
import com.hungrycoders.bookkaro.payment.entity.Payment;
import com.hungrycoders.bookkaro.payment.repository.PaymentRepository;
import com.hungrycoders.bookkaro.payment.entity.PaymentStatus;
import com.hungrycoders.bookkaro.payment.gateway.PaymentGateway.ProviderStatus;
import com.hungrycoders.bookkaro.payment.gateway.PaymentGatewayRouter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Limit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * <b>Reconciliation</b>: the safety net every real payment system has.
 *
 * <p>Browser callbacks get lost (tab closed), webhooks get lost (server down, no public URL in dev).
 * Every minute this job asks the provider about payments still INITIATED:
 * <ul>
 *   <li>provider says paid -> complete as SUCCEEDED (booking gets confirmed or auto-refunded by the saga)</li>
 *   <li>provider says failed/expired, or nothing happened for {@value #ABANDON_AFTER_MINUTES} minutes -> FAILED</li>
 * </ul>
 */
@Component
class PaymentReconciliationJob {

    private static final Logger log = LoggerFactory.getLogger(PaymentReconciliationJob.class);
    static final long ABANDON_AFTER_MINUTES = 40;

    private final PaymentRepository payments;
    private final PaymentGatewayRouter router;
    private final PaymentService service;
    private final ClusterLock clusterLock;
    private final Clock clock;

    PaymentReconciliationJob(PaymentRepository payments, PaymentGatewayRouter router, PaymentService service,
                             ClusterLock clusterLock, Clock clock) {
        this.payments = payments;
        this.router = router;
        this.service = service;
        this.clusterLock = clusterLock;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${bookkaro.payments.reconcile-interval-ms:60000}", initialDelay = 30_000)
    void reconcile() {
        clusterLock.runExclusively("payment.reconciliation", this::reconcileNow);
    }

    void reconcileNow() {
        Instant now = clock.instant();
        for (Payment payment : payments.findByStatusAndCreatedAtBefore(PaymentStatus.INITIATED, now.minusSeconds(60), Limit.of(50))) {
            ProviderStatus status;
            try {
                status = payment.getProviderOrderId() == null
                        ? ProviderStatus.failed("Payment did not complete")   // instant gateway crashed mid-way
                        : router.fetchStatus(router.gatewayNamed(payment.getGateway()), payment.getProviderOrderId());
            } catch (RuntimeException providerDown) {
                log.warn("Reconciliation could not reach {} for payment {}: {}", payment.getGateway(), payment.getId(),
                        providerDown.toString());
                continue;
            }
            boolean abandoned = Duration.between(payment.getCreatedAt(), now).toMinutes() >= ABANDON_AFTER_MINUTES;
            if (status.state() == ProviderStatus.State.PENDING && abandoned) {
                status = ProviderStatus.failed("Checkout abandoned");
            }
            if (status.state() != ProviderStatus.State.PENDING) {
                log.info("Reconciled payment {} -> {}", payment.getId(), status.state());
                service.complete(payment.getId(), status);
            }
        }
    }
}
