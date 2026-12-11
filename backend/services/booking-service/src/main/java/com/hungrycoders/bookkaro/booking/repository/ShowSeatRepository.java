package com.hungrycoders.bookkaro.booking.repository;

import com.hungrycoders.bookkaro.booking.entity.SeatStatus;
import com.hungrycoders.bookkaro.booking.entity.ShowSeat;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface ShowSeatRepository extends JpaRepository<ShowSeat, Long> {

    List<ShowSeat> findByShowIdOrderByRowLabelAscSeatNumberAsc(long showId);

    List<ShowSeat> findByShowIdAndIdIn(long showId, Collection<Long> ids);

    List<ShowSeat> findByBookingIdOrderByRowLabelAscSeatNumberAsc(long bookingId);

    boolean existsByShowId(long showId);

    /**
     * Holds seats with a single conditional UPDATE: only AVAILABLE seats (or ones whose hold expired) change.
     * The row lock serialises concurrent requests for the same seat, so only one succeeds. The caller compares
     * the update count with the number of seats requested and rolls back on a mismatch.
     */
    @Modifying(flushAutomatically = true)
    @Query("""
            update ShowSeat s set s.status = :held, s.bookingId = :bookingId, s.holdExpiresAt = :until
            where s.showId = :showId and s.id in :seatIds
              and (s.status = :available or (s.status = :held and s.holdExpiresAt < :now))""")
    int claim(long showId, Collection<Long> seatIds, long bookingId, Instant until, Instant now,
              SeatStatus available, SeatStatus held);

    @Modifying(flushAutomatically = true)
    @Query("""
            update ShowSeat s set s.status = :booked, s.holdExpiresAt = null
            where s.bookingId = :bookingId and s.status = :held""")
    int markBooked(long bookingId, SeatStatus held, SeatStatus booked);

    @Modifying(flushAutomatically = true)
    @Query("""
            update ShowSeat s set s.status = :available, s.bookingId = null, s.holdExpiresAt = null
            where s.bookingId = :bookingId""")
    int release(long bookingId, SeatStatus available);
}
