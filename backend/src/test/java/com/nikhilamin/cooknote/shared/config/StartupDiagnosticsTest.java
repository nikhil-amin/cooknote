package com.nikhilamin.cooknote.shared.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.nikhilamin.cooknote.account.AdminBootstrapProperties;
import com.nikhilamin.cooknote.photo.PhotoStorageProperties;
import com.nikhilamin.cooknote.shared.security.SessionProperties;
import com.nikhilamin.cooknote.submission.SubmissionProperties;
import java.nio.file.Path;
import java.time.Duration;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.env.MockEnvironment;

@ExtendWith(OutputCaptureExtension.class)
class StartupDiagnosticsTest {

    private static final String USERNAME = "diag-user-7f3a";
    private static final String PASSWORD = "diag-passw0rd-9c1e";

    @Test
    void logsLocationAndSchemaVersionButNoCredentials(CapturedOutput output) {
        MockEnvironment environment = new MockEnvironment()
                .withProperty("spring.datasource.username", USERNAME)
                .withProperty("spring.datasource.password", PASSWORD);
        environment.setActiveProfiles("local");

        StaticListableBeanFactory beans = new StaticListableBeanFactory();
        beans.addBean("connectionDetails", connectionDetails());
        beans.addBean("flyway", flywayAtVersion("1"));

        new StartupDiagnostics(
                        environment,
                        beans.getBeanProvider(JdbcConnectionDetails.class),
                        beans.getBeanProvider(Flyway.class),
                        new SessionProperties(Duration.ofHours(24), Duration.ofDays(14)),
                        analysis(true),
                        new PhotoStorageProperties("photo-store-test", true),
                        new AdminBootstrapProperties(false, null, null))
                .logDiagnostics();

        assertThat(output.getOut())
                .contains("Active profiles: local")
                .contains("host=db.example")
                .contains("port=6543")
                .contains("name=cooknote_dev")
                .contains("Schema version: 1")
                .contains("Admin bootstrap: disabled")
                .contains("Session timeouts: idle 24h, absolute 14d")
                .contains(
                        "Analysis: fake analyzer, failure simulation on, timeout 30s, retry cooldown 60s, max retries 5")
                .contains("Photo storage: "
                        + Path.of("photo-store-test").toAbsolutePath().normalize())
                .doesNotContain(USERNAME)
                .doesNotContain(PASSWORD);
    }

    @Test
    void analysisLineShowsWhenFailureSimulationIsOff(CapturedOutput output) {
        StaticListableBeanFactory beans = new StaticListableBeanFactory();
        new StartupDiagnostics(
                        new MockEnvironment(),
                        beans.getBeanProvider(JdbcConnectionDetails.class),
                        beans.getBeanProvider(Flyway.class),
                        new SessionProperties(Duration.ofHours(24), Duration.ofDays(14)),
                        analysis(false),
                        new PhotoStorageProperties("photo-store-test", true),
                        new AdminBootstrapProperties(false, null, null))
                .logDiagnostics();

        assertThat(output.getOut())
                .contains(
                        "Analysis: fake analyzer, failure simulation off, timeout 30s, retry cooldown 60s, max retries 5");
    }

    private static SubmissionProperties analysis(boolean failureSimulation) {
        return new SubmissionProperties(
                Duration.ofSeconds(60), 5, Duration.ofSeconds(30), Duration.ofMinutes(2), 3, failureSimulation, true);
    }

    @Test
    void formatsDurationsInTheSettingsNotation() {
        assertThat(StartupDiagnostics.format(Duration.ofDays(14))).isEqualTo("14d");
        assertThat(StartupDiagnostics.format(Duration.ofDays(2))).isEqualTo("2d");
        assertThat(StartupDiagnostics.format(Duration.ofHours(24))).isEqualTo("24h");
        assertThat(StartupDiagnostics.format(Duration.ofHours(36))).isEqualTo("36h");
        assertThat(StartupDiagnostics.format(Duration.ofMinutes(15))).isEqualTo("15m");
        assertThat(StartupDiagnostics.format(Duration.ofSeconds(90))).isEqualTo("90s");
    }

    private static JdbcConnectionDetails connectionDetails() {
        return new JdbcConnectionDetails() {
            @Override
            public String getUsername() {
                return USERNAME;
            }

            @Override
            public String getPassword() {
                return PASSWORD;
            }

            @Override
            public String getJdbcUrl() {
                return "jdbc:postgresql://db.example:6543/cooknote_dev?user=" + USERNAME + "&password=" + PASSWORD;
            }
        };
    }

    private static Flyway flywayAtVersion(String version) {
        Flyway flyway = mock(Flyway.class, RETURNS_DEEP_STUBS);
        when(flyway.info().current().getVersion()).thenReturn(MigrationVersion.fromVersion(version));
        return flyway;
    }
}
