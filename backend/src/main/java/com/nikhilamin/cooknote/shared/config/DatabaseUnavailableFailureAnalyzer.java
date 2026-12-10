package com.nikhilamin.cooknote.shared.config;

import java.net.ConnectException;
import org.springframework.boot.diagnostics.AbstractFailureAnalyzer;
import org.springframework.boot.diagnostics.FailureAnalysis;
import org.springframework.core.env.Environment;

/**
 * Turns a refused database connection during startup into an actionable message. Only the host and
 * port are reported; credentials and driver messages are never included.
 */
public class DatabaseUnavailableFailureAnalyzer extends AbstractFailureAnalyzer<ConnectException> {

    private final Environment environment;

    public DatabaseUnavailableFailureAnalyzer(Environment environment) {
        this.environment = environment;
    }

    @Override
    protected FailureAnalysis analyze(Throwable rootFailure, ConnectException cause) {
        DatabaseLocation location = DatabaseLocation.fromJdbcUrl(environment.getProperty("spring.datasource.url"));
        return new FailureAnalysis(
                "Cannot reach PostgreSQL at " + location.hostAndPort() + ".",
                "Start it with `docker compose up -d --wait` from the repository root, "
                        + "or check COOKNOTE_DB_HOST and COOKNOTE_DB_PORT in .env.",
                cause);
    }
}
