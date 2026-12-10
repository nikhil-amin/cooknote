package com.nikhilamin.cooknote.shared.config;

import com.nikhilamin.cooknote.shared.security.SessionProperties;
import java.time.Duration;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Logs where the application is running against once it is ready: active profiles, database
 * host, port and name, the current schema version and the session timeouts (FR-019). Never logs
 * usernames or passwords (FR-014).
 */
@Component
public class StartupDiagnostics {

    private static final Logger log = LoggerFactory.getLogger(StartupDiagnostics.class);

    private final Environment environment;
    private final ObjectProvider<JdbcConnectionDetails> connectionDetails;
    private final ObjectProvider<Flyway> flyway;
    private final SessionProperties sessionProperties;

    public StartupDiagnostics(
            Environment environment,
            ObjectProvider<JdbcConnectionDetails> connectionDetails,
            ObjectProvider<Flyway> flyway,
            SessionProperties sessionProperties) {
        this.environment = environment;
        this.connectionDetails = connectionDetails;
        this.flyway = flyway;
        this.sessionProperties = sessionProperties;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void logDiagnostics() {
        String[] active = environment.getActiveProfiles();
        String profiles = active.length == 0 ? "default" : String.join(", ", active);

        JdbcConnectionDetails details = connectionDetails.getIfAvailable();
        DatabaseLocation location = DatabaseLocation.fromJdbcUrl(details != null ? details.getJdbcUrl() : null);

        log.info("Active profiles: {}", profiles);
        log.info("Database: host={}, port={}, name={}", location.host(), location.port(), location.database());
        log.info("Schema version: {}", schemaVersion());
        log.info(
                "Session timeouts: idle {}, absolute {}",
                format(sessionProperties.idleTimeout()),
                format(sessionProperties.absoluteTimeout()));
    }

    private String schemaVersion() {
        Flyway instance = flyway.getIfAvailable();
        if (instance == null) {
            return "unknown";
        }
        MigrationInfo current = instance.info().current();
        return current != null ? current.getVersion().getVersion() : "none";
    }

    /**
     * A duration in the settings' own notation (14d, 24h, 15m, 90s): the largest whole unit, but
     * days only from 2 days up, so the default 24h is shown as written in .env.example.
     */
    static String format(Duration duration) {
        if (duration.toSecondsPart() != 0 || duration.isZero()) {
            return duration.toSeconds() + "s";
        }
        if (duration.toMinutesPart() != 0) {
            return duration.toMinutes() + "m";
        }
        if (duration.toHoursPart() != 0 || duration.toDays() < 2) {
            return duration.toHours() + "h";
        }
        return duration.toDays() + "d";
    }
}
