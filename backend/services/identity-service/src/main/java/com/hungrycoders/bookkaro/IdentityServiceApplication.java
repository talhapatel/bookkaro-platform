package com.hungrycoders.bookkaro;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * identity-service: users, sign-up and login. Issues the JWT that every other service verifies.
 *
 * <p>In the root package so component scanning picks up both this service and the common library.
 */
@SpringBootApplication
public class IdentityServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(IdentityServiceApplication.class, args);
    }
}
