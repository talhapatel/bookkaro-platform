package com.hungrycoders.bookkaro.it;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * A REAL Postgres (the same pgvector image as docker-compose) started in Docker for the tests.
 * {@code @ServiceConnection} points the DataSource at it - no URLs or passwords to configure.
 * Why not H2? It lacks what we rely on (SKIP LOCKED, advisory locks, partial indexes, pgvector).
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfig {

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
        return new PostgreSQLContainer(DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres"));
    }
}
