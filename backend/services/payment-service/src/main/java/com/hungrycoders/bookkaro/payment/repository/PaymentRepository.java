package com.hungrycoders.bookkaro.payment.repository;

import com.hungrycoders.bookkaro.payment.entity.Payment;
import com.hungrycoders.bookkaro.payment.entity.PaymentStatus;
import com.hungrycoders.bookkaro.contracts.payment.PaymentMethod;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;

import java.util.List;
import java.util.Optional;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    List<Payment> findByBookingIdAndUserIdOrderByCreatedAtDesc(long bookingId, long userId);

    boolean existsByBookingIdAndStatus(long bookingId, PaymentStatus status);

    Optional<Payment> findFirstByBookingIdAndStatus(long bookingId, PaymentStatus status);

    Optional<Payment> findByProviderOrderId(String providerOrderId);

    Optional<Payment> findByIdAndUserId(long id, long userId);

    /** Hosted attempts without an order ID need provider investigation, rather than a guessed failure. */
    @Query("""
            select p from Payment p where p.status = :status and p.createdAt < :before
              and (p.providerOrderId is not null or p.method in :instantMethods)
            order by p.createdAt
            """)
    List<Payment> findReconciliationCandidates(PaymentStatus status, Instant before,
                                               List<PaymentMethod> instantMethods, Limit limit);
}
