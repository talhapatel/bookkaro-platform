package com.hungrycoders.bookkaro.it;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * A REAL Postgres (the same pgvector image as docker-compose) started in Docker for the tests.
 *
 * <p>{@code @ServiceConnection} tells Spring Boot to point the DataSource at this container - no URLs
 * or passwords to configure. The container is a bean, so it is started once and shared by every
 * integration test that uses the same (cached) application context.
 *
 * <p>Why not H2? H2 does not support our Postgres features (partial unique indexes, SKIP LOCKED,
 * advisory locks, pgvector). Testing against a different database hides real bugs.
 */
@TestConfiguration(proxyBeanMethods = false)
class TestcontainersConfig {

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
        return new PostgreSQLContainer(DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres"));
    }
}
