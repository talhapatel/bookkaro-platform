package com.hungrycoders.bookkaro.payment.repository;

import com.hungrycoders.bookkaro.payment.entity.Payment;
import com.hungrycoders.bookkaro.payment.entity.PaymentStatus;
import com.hungrycoders.bookkaro.contracts.payment.PaymentMethod;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;

import java.util.List;
import java.util.Optional;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    List<Payment> findByBookingIdAndUserIdOrderByCreatedAtDesc(long bookingId, long userId);

    boolean existsByBookingIdAndStatus(long bookingId, PaymentStatus status);

    Optional<Payment> findFirstByBookingIdAndStatus(long bookingId, PaymentStatus status);

    Optional<Payment> findByProviderOrderId(String providerOrderId);

    Optional<Payment> findByIdAndUserId(long id, long userId);

    /** An unfinished hosted checkout we can reopen instead of creating a second one. */
    Optional<Payment> findFirstByBookingIdAndMethodAndStatusAndProviderOrderIdNotNullAndCreatedAtAfterOrderByCreatedAtDesc(
            long bookingId, PaymentMethod method, PaymentStatus status, Instant after);

    List<Payment> findByStatusAndCreatedAtBefore(PaymentStatus status, Instant before, Limit limit);
}
