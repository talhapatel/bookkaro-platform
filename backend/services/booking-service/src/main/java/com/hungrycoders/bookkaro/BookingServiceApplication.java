package com.hungrycoders.bookkaro;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * booking-service: seat inventory, holds, pricing, coupons and bookings. Keeps its own copy of show data from catalog events.
 *
 * <p>This class sits in the ROOT package {@code com.hungrycoders.bookkaro} on purpose: component scanning then
 * finds this service's own code ({@code ...booking}) AND the shared building blocks of the common library
 * ({@code ...common}) - and nothing else, because no other service's code is on the classpath.
 */
@SpringBootApplication
public class BookingServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(BookingServiceApplication.class, args);
    }
}
