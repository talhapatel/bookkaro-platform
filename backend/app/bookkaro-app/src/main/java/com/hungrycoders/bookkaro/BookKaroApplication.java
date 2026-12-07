package com.hungrycoders.bookkaro;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * COMPOSITION ROOT of the modular monolith.
 *
 * <p>This module contains almost no code: it only puts all module jars on the classpath and starts
 * Spring. Because every module lives under {@code com.hungrycoders.bookkaro}, component scanning
 * finds all of them. To split into microservices you create one such app per module
 * (e.g. a "booking-service" app that depends on booking-core only).
 */
@SpringBootApplication
public class BookKaroApplication {

    public static void main(String[] args) {
        SpringApplication.run(BookKaroApplication.class, args);
    }
}
