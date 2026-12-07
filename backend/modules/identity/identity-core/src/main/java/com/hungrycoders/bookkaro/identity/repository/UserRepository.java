package com.hungrycoders.bookkaro.identity.repository;

import com.hungrycoders.bookkaro.identity.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/** Pattern: <b>Repository</b> - a collection-like interface; Spring Data writes the SQL for us. */
public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);
}
