package com.nikhilamin.cooknote.shared.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.config.ConfigDataEnvironmentPostProcessor;
import org.springframework.boot.diagnostics.FailureAnalysis;
import org.springframework.core.Ordered;
import org.springframework.mock.env.MockEnvironment;

class RequiredSettingsCheckTest {

    private static final String USERNAME = "secret-user";

    private final RequiredSettingsCheck check = new RequiredSettingsCheck();
    private final SpringApplication application = new SpringApplication();

    @Test
    void failsNamingTheSettingWhenPasswordIsMissing() {
        MockEnvironment environment = new MockEnvironment().withProperty("spring.datasource.username", USERNAME);

        assertThatExceptionOfType(MissingRequiredSettingException.class)
                .isThrownBy(() -> check.postProcessEnvironment(environment, application))
                .satisfies(ex -> assertThat(ex.getSettingName()).isEqualTo("COOKNOTE_DB_PASSWORD"))
                .withMessageContaining("COOKNOTE_DB_PASSWORD")
                .withMessageNotContaining(USERNAME);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "\t"})
    void failsWhenPasswordIsBlank(String blank) {
        MockEnvironment environment = new MockEnvironment().withProperty("cooknote.database.password", blank);

        assertThatExceptionOfType(MissingRequiredSettingException.class)
                .isThrownBy(() -> check.postProcessEnvironment(environment, application))
                .withMessageContaining("COOKNOTE_DB_PASSWORD");
    }

    @Test
    void passesWhenPasswordIsSet() {
        MockEnvironment environment = new MockEnvironment().withProperty("cooknote.database.password", "anything");

        assertThatCode(() -> check.postProcessEnvironment(environment, application))
                .doesNotThrowAnyException();
    }

    @Test
    void runsAfterConfigDataIsLoaded() {
        assertThat(check.getOrder()).isGreaterThan(ConfigDataEnvironmentPostProcessor.ORDER);
        assertThat(check.getOrder()).isEqualTo(Ordered.LOWEST_PRECEDENCE);
    }

    @Test
    void failureAnalysisNamesTheSettingAndTheExampleFile() {
        FailureAnalysis analysis = new MissingRequiredSettingFailureAnalyzer()
                .analyze(new IllegalStateException(
                        "wrapper", new MissingRequiredSettingException("COOKNOTE_DB_PASSWORD")));

        assertThat(analysis).isNotNull();
        assertThat(analysis.getDescription()).isEqualTo("Required setting COOKNOTE_DB_PASSWORD is not set.");
        assertThat(analysis.getAction()).isEqualTo("Copy .env.example to .env and set a value.");
    }

    @Test
    void failureAnalysisNeverContainsConfiguredValues() {
        FailureAnalysis analysis = new MissingRequiredSettingFailureAnalyzer()
                .analyze(new MissingRequiredSettingException("COOKNOTE_DB_PASSWORD"));

        assertThat(analysis.getDescription() + analysis.getAction())
                .doesNotContain(USERNAME)
                .doesNotContain("change-me");
    }
}
