package com.hungrycoders.bookkaro.booking.repository;

import com.hungrycoders.bookkaro.booking.entity.Booking;
import com.hungrycoders.bookkaro.booking.entity.BookingStatus;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface BookingRepository extends JpaRepository<Booking, Long> {

    Optional<Booking> findByIdAndUserId(long id, long userId);

    List<Booking> findByUserIdOrderByCreatedAtDesc(long userId, Pageable page);

    List<Booking> findByStatusAndHoldExpiresAtBefore(BookingStatus status, Instant now, Limit limit);

    List<Booking> findByShowIdAndStatusIn(long showId, Collection<BookingStatus> statuses);

    List<Booking> findByStatusOrderByCreatedAtDesc(BookingStatus status, Pageable page);

    long countByStatus(BookingStatus status);

    @Query("select coalesce(sum(b.total), 0) from Booking b where b.status = :status")
    BigDecimal sumTotalByStatus(BookingStatus status);
}
