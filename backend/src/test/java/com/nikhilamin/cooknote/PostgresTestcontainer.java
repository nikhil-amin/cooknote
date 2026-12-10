package com.nikhilamin.cooknote;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Shared PostgreSQL container for integration tests. The container is static, so it starts once
 * per JVM and is reused by every test context that imports this configuration.
 */
@TestConfiguration(proxyBeanMethods = false)
public class PostgresTestcontainer {

    static final String IMAGE = "postgres:18-alpine";

    private static final PostgreSQLContainer CONTAINER = new PostgreSQLContainer(IMAGE)
            // Spring caches one application context, with its own connection pool, per distinct test
            // configuration; the default of 100 connections runs out once enough contexts are cached.
            .withCommand("postgres", "-c", "max_connections=400");

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgresContainer() {
        return CONTAINER;
    }

    /**
     * Connection details of the shared container, started if needed, for tests that start an
     * application context themselves (e.g. restart survival).
     */
    public static ConnectionDetails connectionDetails() {
        if (!CONTAINER.isRunning()) {
            CONTAINER.start();
        }
        return new ConnectionDetails(CONTAINER.getJdbcUrl(), CONTAINER.getUsername(), CONTAINER.getPassword());
    }

    public record ConnectionDetails(String jdbcUrl, String username, String password) {}
}
