package com.hungrycoders.bookkaro;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * notification-service: email / SMS / in-app messages. Only REACTS to events, nobody calls it to send.
 *
 * <p>In the root package so component scanning picks up both this service and the common library.
 */
@SpringBootApplication
public class NotificationServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(NotificationServiceApplication.class, args);
    }
}
