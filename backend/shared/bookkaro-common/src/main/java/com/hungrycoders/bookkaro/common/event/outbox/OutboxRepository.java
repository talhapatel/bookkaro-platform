package com.hungrycoders.bookkaro.common.event.outbox;

import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

interface OutboxRepository extends JpaRepository<OutboxMessage, Long> {

    @Query("select m.id from OutboxMessage m where m.status = 'PENDING' and m.nextAttemptAt <= :now order by m.id")
    List<Long> findDueIds(@Param("now") Instant now, Limit limit);

    /**
     * SELECT ... FOR UPDATE SKIP LOCKED: if two app instances run the relay, each grabs different rows.
     * (lock timeout -2 = SKIP LOCKED in Hibernate)
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
    @Query("select m from OutboxMessage m where m.id = :id and m.status = 'PENDING'")
    Optional<OutboxMessage> lockPending(@Param("id") Long id);

    long countByStatus(OutboxMessage.Status status);
}
