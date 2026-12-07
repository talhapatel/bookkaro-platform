package com.hungrycoders.bookkaro.catalog.repository;

import com.hungrycoders.bookkaro.catalog.entity.Show;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface ShowRepository extends JpaRepository<Show, Long> {

    /** Classic interval overlap test: A.start < B.end AND A.end > B.start. */
    @Query("""
            select count(s) > 0 from Show s
            where s.screen.id = :screenId and s.status = 'SCHEDULED'
              and s.startTime < :end and s.endTime > :start""")
    boolean overlaps(Long screenId, LocalDateTime start, LocalDateTime end);

    @Query("""
            select s from Show s
              join fetch s.movie m
              join fetch s.screen sc
              join fetch sc.venue v
              join fetch v.city c
            where s.id = :id""")
    Optional<Show> findDetailed(Long id);

    /**
     * One query for the whole "showtimes" page, all associations fetched -> no N+1.
     * Null parameters mean "no filter".
     */
    @Query("""
            select s from Show s
              join fetch s.movie m
              join fetch s.screen sc
              join fetch sc.venue v
              join fetch v.city c
            where s.status = 'SCHEDULED'
              and s.startTime >= :from and s.startTime < :to
              and (:movieId is null or m.id = :movieId)
              and (:city is null or lower(c.name) = lower(cast(:city as string)))
              and (:venueId is null or v.id = :venueId)
            order by v.name, s.startTime""")
    List<Show> search(Long movieId, String city, Long venueId, LocalDateTime from, LocalDateTime to);
}
