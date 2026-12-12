package com.hungrycoders.bookkaro.payment.scheduler;

import com.hungrycoders.bookkaro.payment.service.PaymentService;
import com.hungrycoders.bookkaro.common.cluster.ClusterLock;
import com.hungrycoders.bookkaro.contracts.payment.PaymentMethod;
import com.hungrycoders.bookkaro.payment.entity.Payment;
import com.hungrycoders.bookkaro.payment.repository.PaymentRepository;
import com.hungrycoders.bookkaro.payment.gateway.PaymentGateway;
import com.hungrycoders.bookkaro.payment.gateway.PaymentGateway.ProviderStatus;
import com.hungrycoders.bookkaro.payment.gateway.PaymentGatewayRouter;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The safety net for lost callbacks and webhooks, tested with mocks and a fixed clock ("time travel"). */
class PaymentReconciliationJobTest {

    private static final Instant NOW = Instant.parse("2026-12-07T12:00:00Z");

    private final PaymentRepository payments = mock(PaymentRepository.class);
    private final PaymentGatewayRouter router = mock(PaymentGatewayRouter.class);
    private final PaymentService service = mock(PaymentService.class);
    private final PaymentGateway razorpay = mock(PaymentGateway.class);
    private final PaymentReconciliationJob job = new PaymentReconciliationJob(payments, router, service,
            mock(ClusterLock.class), Clock.fixed(NOW, ZoneOffset.UTC));

    private Payment hostedPayment(long id, int minutesOld) {
        Payment p = new Payment(1, 2, new BigDecimal("500"), PaymentMethod.RAZORPAY, "razorpay", "Razorpay Checkout");
        ReflectionTestUtils.setField(p, "id", id);
        ReflectionTestUtils.setField(p, "createdAt", NOW.minusSeconds(minutesOld * 60L));
        p.awaitCustomer("order_" + id, "{}");
        return p;
    }

    @Test
    void completesPaymentsTheProviderSaysArePaid() {
        when(payments.findReconciliationCandidates(any(), any(), any(), any())).thenReturn(List.of(hostedPayment(7, 5)));
        when(router.gatewayNamed("razorpay")).thenReturn(razorpay);
        when(router.fetchStatus(razorpay, "order_7")).thenReturn(ProviderStatus.succeeded("pay_7"));

        job.reconcileNow();

        verify(service).complete(eq(7L), argThat(s -> s.state() == ProviderStatus.State.SUCCEEDED));
    }

    @Test
    void leavesRecentPendingPaymentsAlone() {
        when(payments.findReconciliationCandidates(any(), any(), any(), any())).thenReturn(List.of(hostedPayment(8, 5)));
        when(router.gatewayNamed("razorpay")).thenReturn(razorpay);
        when(router.fetchStatus(razorpay, "order_8")).thenReturn(ProviderStatus.pending());

        job.reconcileNow();

        verify(service, never()).complete(any(Long.class), any());
    }

    @Test
    void doesNotGuessAnOutcomeForOlderPendingCheckouts() {
        when(payments.findReconciliationCandidates(any(), any(), any(), any())).thenReturn(List.of(hostedPayment(9, 60)));
        when(router.gatewayNamed("razorpay")).thenReturn(razorpay);
        when(router.fetchStatus(razorpay, "order_9")).thenReturn(ProviderStatus.pending());

        job.reconcileNow();

        verify(service, never()).complete(any(Long.class), any());
    }
}
