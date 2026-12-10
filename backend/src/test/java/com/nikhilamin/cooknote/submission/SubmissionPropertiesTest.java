package com.nikhilamin.cooknote.submission;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

/** contracts/configuration.md: binding, defaults and startup rules. */
class SubmissionPropertiesTest {

    private static Map<String, String> defaults() {
        Map<String, String> values = new HashMap<>();
        values.put("cooknote.analysis.retry-cooldown", "60s");
        values.put("cooknote.analysis.max-retries", "5");
        values.put("cooknote.analysis.timeout", "30s");
        values.put("cooknote.analysis.lease", "2m");
        values.put("cooknote.analysis.max-recoveries", "3");
        values.put("cooknote.analysis.fake-failure-simulation", "false");
        values.put("cooknote.analysis.poller-enabled", "true");
        return values;
    }

    @Test
    void bindsEveryValue() {
        SubmissionProperties properties = bind(defaults());

        assertThat(properties.retryCooldown()).isEqualTo(Duration.ofSeconds(60));
        assertThat(properties.maxRetries()).isEqualTo(5);
        assertThat(properties.timeout()).isEqualTo(Duration.ofSeconds(30));
        assertThat(properties.lease()).isEqualTo(Duration.ofMinutes(2));
        assertThat(properties.maxRecoveries()).isEqualTo(3);
        assertThat(properties.fakeFailureSimulation()).isFalse();
        assertThat(properties.pollerEnabled()).isTrue();
    }

    @Test
    void zeroCountsAreAllowed() {
        Map<String, String> values = defaults();
        values.put("cooknote.analysis.max-retries", "0");
        values.put("cooknote.analysis.max-recoveries", "0");

        assertThat(bind(values).maxRetries()).isZero();
    }

    @Test
    void nonPositiveDurationFailsNamingTheSetting() {
        Map<String, String> values = defaults();
        values.put("cooknote.analysis.retry-cooldown", "0s");

        assertThatThrownBy(() -> bind(values))
                .isInstanceOf(BindException.class)
                .rootCause()
                .hasMessageContaining("COOKNOTE_SUBMISSION_RETRY_COOLDOWN");
    }

    @Test
    void negativeCountFailsNamingTheSetting() {
        Map<String, String> values = defaults();
        values.put("cooknote.analysis.max-recoveries", "-1");

        assertThatThrownBy(() -> bind(values))
                .isInstanceOf(BindException.class)
                .rootCause()
                .hasMessageContaining("COOKNOTE_ANALYSIS_MAX_RECOVERIES");
    }

    @Test
    void leaseNotLongerThanTimeoutFails() {
        Map<String, String> values = defaults();
        values.put("cooknote.analysis.lease", "30s");

        assertThatThrownBy(() -> bind(values))
                .isInstanceOf(BindException.class)
                .rootCause()
                .hasMessageContaining("COOKNOTE_ANALYSIS_LEASE")
                .hasMessageContaining("COOKNOTE_ANALYSIS_TIMEOUT");
    }

    private static SubmissionProperties bind(Map<String, String> values) {
        return new Binder(new MapConfigurationPropertySource(values))
                .bind("cooknote.analysis", SubmissionProperties.class)
                .get();
    }
}
