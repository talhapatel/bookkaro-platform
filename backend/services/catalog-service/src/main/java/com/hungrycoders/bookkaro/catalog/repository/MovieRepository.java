package com.hungrycoders.bookkaro.catalog.repository;

import com.hungrycoders.bookkaro.catalog.entity.Movie;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.List;
import java.util.Optional;

/** JpaSpecificationExecutor lets the service combine optional filters at runtime (see MovieSpecifications). */
public interface MovieRepository extends JpaRepository<Movie, Long>, JpaSpecificationExecutor<Movie> {

    Optional<Movie> findByTitleIgnoreCase(String title);

    List<Movie> findByPosterUrlIsNull();
}
