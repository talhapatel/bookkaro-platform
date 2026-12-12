package com.hungrycoders.bookkaro.payment.scheduler;

import com.hungrycoders.bookkaro.payment.service.PaymentService;
import com.hungrycoders.bookkaro.common.cluster.ClusterLock;
import com.hungrycoders.bookkaro.contracts.payment.PaymentMethod;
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
import java.time.Instant;
import java.util.List;

/**
 * Checks initiated payments with a provider reference after a lost callback or webhook.
 * An unresolved hosted checkout keeps its attempt until the provider reports a terminal outcome.
 */
@Component
class PaymentReconciliationJob {

    private static final Logger log = LoggerFactory.getLogger(PaymentReconciliationJob.class);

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
        for (Payment payment : payments.findReconciliationCandidates(PaymentStatus.INITIATED, now.minusSeconds(60),
                List.of(PaymentMethod.CARD, PaymentMethod.UPI), Limit.of(50))) {
            ProviderStatus status;
            try {
                status = payment.getProviderOrderId() == null
                        ? ProviderStatus.failed("Payment did not complete")   // instant gateway failed part way
                        : router.fetchStatus(router.gatewayNamed(payment.getGateway()), payment.getProviderOrderId());
            } catch (RuntimeException providerDown) {
                log.warn("Reconciliation could not reach {} for payment {}: {}", payment.getGateway(), payment.getId(),
                        providerDown.toString());
                continue;
            }
            if (status.state() != ProviderStatus.State.PENDING) {
                log.info("Reconciled payment {} -> {}", payment.getId(), status.state());
                service.complete(payment.getId(), status);
            }
        }
    }
}
