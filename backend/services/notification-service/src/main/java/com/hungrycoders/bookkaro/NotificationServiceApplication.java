package com.hungrycoders.bookkaro;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * notification-service: email / SMS / in-app messages. Only REACTS to events, nobody calls it to send.
 *
 * <p>This class sits in the ROOT package {@code com.hungrycoders.bookkaro} on purpose: component scanning then
 * finds this service's own code ({@code ...notification}) AND the shared building blocks of the common library
 * ({@code ...common}) - and nothing else, because no other service's code is on the classpath.
 */
@SpringBootApplication
public class NotificationServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(NotificationServiceApplication.class, args);
    }
}
