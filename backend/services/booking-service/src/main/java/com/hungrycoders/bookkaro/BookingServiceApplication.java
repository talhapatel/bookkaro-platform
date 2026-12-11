package com.hungrycoders.bookkaro;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * booking-service: seat inventory, holds, pricing, coupons and bookings. Keeps its own copy of show data from catalog events.
 *
 * <p>In the root package so component scanning picks up both this service and the common library.
 */
@SpringBootApplication
public class BookingServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(BookingServiceApplication.class, args);
    }
}
