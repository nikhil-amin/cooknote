package com.nikhilamin.cooknote.shared.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.stream.StreamSupport;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.PropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Integration tests must never touch the developer's local database or read the root .env file. */
@SpringBootTest
@Import(PostgresTestcontainer.class)
class TestIsolationIT {

    private static final String DEFAULT_LOCAL_DB_PORT = "5432";

    @Autowired
    private DataSource dataSource;

    @Autowired
    private PostgreSQLContainer postgresContainer;

    @Autowired
    private ConfigurableEnvironment environment;

    @Test
    void dataSourcePointsToTheTestcontainer() throws SQLException {
        String url;
        try (Connection connection = dataSource.getConnection()) {
            url = connection.getMetaData().getURL();
        }

        String containerHostPort = postgresContainer.getHost() + ":"
                + postgresContainer.getMappedPort(PostgreSQLContainer.POSTGRESQL_PORT);
        assertThat(url).contains(containerHostPort);

        String localPort = System.getenv().getOrDefault("COOKNOTE_DB_PORT", DEFAULT_LOCAL_DB_PORT);
        assertThat(url).doesNotContain(":" + localPort + "/");
    }

    @Test
    void testProfileIsActive() {
        assertThat(environment.getActiveProfiles()).contains("test");
    }

    @Test
    void dotEnvFileIsNotImported() {
        assertThat(StreamSupport.stream(environment.getPropertySources().spliterator(), false)
                        .map(PropertySource::getName))
                .noneMatch(name -> name.contains(".env"));
    }
}
