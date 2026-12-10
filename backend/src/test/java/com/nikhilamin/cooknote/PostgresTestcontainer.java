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

    private static final PostgreSQLContainer CONTAINER = new PostgreSQLContainer(IMAGE);

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgresContainer() {
        return CONTAINER;
    }
}
