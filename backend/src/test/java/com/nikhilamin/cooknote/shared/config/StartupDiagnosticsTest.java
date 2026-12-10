package com.nikhilamin.cooknote.shared.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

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
                        beans.getBeanProvider(Flyway.class))
                .logDiagnostics();

        assertThat(output.getOut())
                .contains("Active profiles: local")
                .contains("host=db.example")
                .contains("port=6543")
                .contains("name=cooknote_dev")
                .contains("Schema version: 1")
                .doesNotContain(USERNAME)
                .doesNotContain(PASSWORD);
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
