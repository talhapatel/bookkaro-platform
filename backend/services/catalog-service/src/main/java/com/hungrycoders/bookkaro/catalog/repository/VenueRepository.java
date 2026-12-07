package com.hungrycoders.bookkaro.catalog.repository;

import com.hungrycoders.bookkaro.catalog.entity.Venue;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface VenueRepository extends JpaRepository<Venue, Long> {

    @Query("select v from Venue v join fetch v.city c where lower(c.name) = lower(:city) order by v.name")
    List<Venue> findByCity(String city);

    Optional<Venue> findByNameIgnoreCase(String name);
}
