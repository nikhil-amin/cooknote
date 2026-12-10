package com.nikhilamin.cooknote.shared.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.ConnectException;
import org.junit.jupiter.api.Test;
import org.springframework.boot.diagnostics.FailureAnalysis;
import org.springframework.mock.env.MockEnvironment;

class DatabaseUnavailableFailureAnalyzerTest {

    private static final String USERNAME = "secret-user";
    private static final String PASSWORD = "s3cr3t-passw0rd";

    private final MockEnvironment environment = new MockEnvironment()
            .withProperty("spring.datasource.url", "jdbc:postgresql://db.local:6543/cooknote?ssl=false")
            .withProperty("spring.datasource.username", USERNAME)
            .withProperty("spring.datasource.password", PASSWORD);

    private final DatabaseUnavailableFailureAnalyzer analyzer = new DatabaseUnavailableFailureAnalyzer(environment);

    @Test
    void namesHostAndPortAndHowToStartTheDatabase() {
        FailureAnalysis analysis = analyzer.analyze(connectionRefused());

        assertThat(analysis).isNotNull();
        assertThat(analysis.getDescription()).isEqualTo("Cannot reach PostgreSQL at db.local:6543.");
        assertThat(analysis.getAction()).contains("docker compose up -d --wait");
    }

    @Test
    void neverContainsCredentials() {
        FailureAnalysis analysis = analyzer.analyze(connectionRefused());

        assertThat(analysis.getDescription() + analysis.getAction())
                .doesNotContain(USERNAME)
                .doesNotContain(PASSWORD);
    }

    @Test
    void ignoresUnrelatedFailures() {
        assertThat(analyzer.analyze(new IllegalStateException("unrelated"))).isNull();
    }

    private static Throwable connectionRefused() {
        return new IllegalStateException(
                "Unable to obtain connection",
                new RuntimeException("driver", new ConnectException("Connection refused")));
    }
}
