package com.hungrycoders.bookkaro.catalog.repository;

import com.hungrycoders.bookkaro.catalog.entity.Screen;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface ScreenRepository extends JpaRepository<Screen, Long> {

    List<Screen> findByVenueIdOrderByName(Long venueId);

    /** @EntityGraph = "load these associations in the same query" (alternative to JOIN FETCH). */
    @EntityGraph(attributePaths = {"seats", "venue", "venue.city"})
    @Query("select s from Screen s where s.id = :id")
    Optional<Screen> findWithSeats(Long id);
}
