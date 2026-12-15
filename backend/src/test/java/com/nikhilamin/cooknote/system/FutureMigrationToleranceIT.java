package com.nikhilamin.cooknote.system;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nikhilamin.cooknote.CookNoteApplication;
import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.PostgresTestcontainer.ConnectionDetails;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * A rollback starts the previous release against a database that the newer, failed release already
 * migrated (decision 0024: migrations only add). Normal starts refuse such a database; the rollback
 * start sets {@code spring.flyway.ignore-migration-patterns} to {@code *:future} and works.
 *
 * <p>The "newer" migration is a test-only file in {@code db/future-test}, applied straight through
 * Flyway to a database of its own, so no real migration is involved. Each start is a separate
 * application, not a cached test context.
 */
class FutureMigrationToleranceIT {

    @Test
    void aNormalStartRefusesANewerSchemaAndTheRollbackStartAcceptsIt() throws SQLException {
        ConnectionDetails shared = PostgresTestcontainer.connectionDetails();
        String database = "future_" + UUID.randomUUID().toString().replace("-", "");
        createDatabase(shared, database);
        ConnectionDetails db =
                new ConnectionDetails(withDatabase(shared.jdbcUrl(), database), shared.username(), shared.password());

        // The newer release: every real migration plus one this release does not have.
        Flyway.configure()
                .dataSource(db.jdbcUrl(), db.username(), db.password())
                .locations("classpath:db/migration", "classpath:db/future-test")
                .load()
                .migrate();

        assertThatThrownBy(() -> start(db).close()).hasStackTraceContaining("FlywayValidateException");

        try (ConfigurableApplicationContext context = start(db, "--spring.flyway.ignore-migration-patterns=*:future")) {
            assertThat(context.isRunning()).isTrue();
        }
    }

    private static void createDatabase(ConnectionDetails shared, String name) throws SQLException {
        try (Connection connection =
                        DriverManager.getConnection(shared.jdbcUrl(), shared.username(), shared.password());
                var statement = connection.createStatement()) {
            statement.execute("CREATE DATABASE " + name);
        }
    }

    /** The same server, another database: swaps the name after the last slash, before any options. */
    private static String withDatabase(String jdbcUrl, String database) {
        int slash = jdbcUrl.lastIndexOf('/');
        int options = jdbcUrl.indexOf('?', slash);
        return jdbcUrl.substring(0, slash + 1) + database + (options < 0 ? "" : jdbcUrl.substring(options));
    }

    private static ConfigurableApplicationContext start(ConnectionDetails db, String... extraArguments) {
        String[] arguments = new String[3 + extraArguments.length];
        arguments[0] = "--spring.datasource.url=" + db.jdbcUrl();
        arguments[1] = "--spring.datasource.username=" + db.username();
        arguments[2] = "--spring.datasource.password=" + db.password();
        System.arraycopy(extraArguments, 0, arguments, 3, extraArguments.length);
        // Command-line arguments outrank application.yaml.
        return new SpringApplicationBuilder(CookNoteApplication.class)
                .profiles("test")
                .run(prepend("--server.port=0", arguments));
    }

    private static String[] prepend(String first, String[] rest) {
        String[] all = new String[rest.length + 1];
        all[0] = first;
        System.arraycopy(rest, 0, all, 1, rest.length);
        return all;
    }
}
