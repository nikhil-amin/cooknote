package com.nikhilamin.cooknote.shared.config;

import com.nikhilamin.cooknote.account.AdminBootstrapProperties;
import com.nikhilamin.cooknote.photo.PhotoStorageProperties;
import com.nikhilamin.cooknote.shared.security.SessionProperties;
import com.nikhilamin.cooknote.submission.SubmissionProperties;
import com.nikhilamin.cooknote.submission.analysis.AiProperties;
import com.nikhilamin.cooknote.submission.analysis.AnalyzerDefaults;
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
 * host, port and name, the current schema version, the session timeouts and the
 * analysis settings, the photo folder and whether the admin bootstrap is enabled. Never logs usernames or passwords
 *, and names removed settings without their values.
 */
@Component
public class StartupDiagnostics {

    private static final Logger log = LoggerFactory.getLogger(StartupDiagnostics.class);

    private final Environment environment;
    private final ObjectProvider<JdbcConnectionDetails> connectionDetails;
    private final ObjectProvider<Flyway> flyway;
    private final SessionProperties sessionProperties;
    private final SubmissionProperties submissionProperties;
    private final AiProperties aiProperties;
    private final PhotoStorageProperties photoProperties;
    private final AdminBootstrapProperties bootstrapProperties;

    public StartupDiagnostics(
            Environment environment,
            ObjectProvider<JdbcConnectionDetails> connectionDetails,
            ObjectProvider<Flyway> flyway,
            SessionProperties sessionProperties,
            SubmissionProperties submissionProperties,
            AiProperties aiProperties,
            PhotoStorageProperties photoProperties,
            AdminBootstrapProperties bootstrapProperties) {
        this.environment = environment;
        this.connectionDetails = connectionDetails;
        this.flyway = flyway;
        this.sessionProperties = sessionProperties;
        this.submissionProperties = submissionProperties;
        this.aiProperties = aiProperties;
        this.photoProperties = photoProperties;
        this.bootstrapProperties = bootstrapProperties;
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
        logAnalysis();
        // The absolute path is not a secret, and shows where a relative setting points.
        if (photoProperties.isS3()) {
            // The bucket name and Region only; never the access key.
            log.info(
                    "Photo storage: s3, bucket={}, region={}",
                    photoProperties.s3().bucket(),
                    photoProperties.s3().region());
        } else {
            log.info("Photo storage: local, {}", photoProperties.root());
        }
        log.info("Admin bootstrap: {}", bootstrapProperties.enabled() ? "enabled" : "disabled");
    }

    private void logAnalysis() {
        log.info(
                "Analysis: {}, timeout {}s, retry cooldown {}s, max retries {}",
                aiProperties.configured()
                        ? aiProperties.provider()
                        : "not set up; entries wait until COOKNOTE_ANALYZER is set",
                submissionProperties.timeout().toSeconds(),
                submissionProperties.retryCooldown().toSeconds(),
                submissionProperties.maxRetries());
        if (environment.getProperty(AnalyzerDefaults.REMOVED_FAKE_PROPERTY, Boolean.class, false)) {
            log.warn("COOKNOTE_ANALYZER=fake: the fake analyzer was removed, so AI analysis is not set up.");
        }
        if (environment.containsProperty("COOKNOTE_FAKE_ANALYZER_FAILURE_SIMULATION")) {
            log.warn("COOKNOTE_FAKE_ANALYZER_FAILURE_SIMULATION is ignored: the fake analyzer was removed.");
        }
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
