package com.hungrycoders.bookkaro;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * catalog-service: cities, cinemas, screens, movies and the show schedule (read-heavy, cached).
 *
 * <p>This class sits in the ROOT package {@code com.hungrycoders.bookkaro} on purpose: component scanning then
 * finds this service's own code ({@code ...catalog}) AND the shared building blocks of the common library
 * ({@code ...common}) - and nothing else, because no other service's code is on the classpath.
 */
@SpringBootApplication
public class CatalogServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(CatalogServiceApplication.class, args);
    }
}
