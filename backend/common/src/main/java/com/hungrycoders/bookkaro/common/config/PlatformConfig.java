package com.hungrycoders.bookkaro.common.config;

import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;

/** Cross-cutting infrastructure beans every service gets from the common library. */
@Configuration
@EnableScheduling
class PlatformConfig {

    /**
     * Inject a Clock instead of calling Instant.now() everywhere:
     * tests can then use Clock.fixed(...) and "time travel" (e.g. to expire a seat hold).
     */
    @Bean
    Clock clock() {
        return Clock.systemDefaultZone();
    }

    @Bean
    TransactionTemplate transactionTemplate(PlatformTransactionManager txManager) {
        return new TransactionTemplate(txManager);
    }

    /**
     * <b>Circuit Breaker</b> defaults: if 50% of the last 10 calls to a dependency (payment gateway,
     * LLM) fail, stop calling it for 20s and fail fast instead of piling up waiting threads.
     */
    @Bean
    CircuitBreakerRegistry circuitBreakerRegistry() {
        return CircuitBreakerRegistry.of(CircuitBreakerConfig.custom()
                .slidingWindowSize(10)
                .minimumNumberOfCalls(5)
                .failureRateThreshold(50)
                .waitDurationInOpenState(Duration.ofSeconds(20))
                .permittedNumberOfCallsInHalfOpenState(2)
                .build());
    }
}
