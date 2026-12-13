package com.nikhilamin.cooknote.account;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.diagnostics.FailureAnalysis;
import org.springframework.boot.diagnostics.FailureAnalyzer;
import org.springframework.core.io.support.SpringFactoriesLoader;

class AdminBootstrapFailureAnalyzerTest {

    @Test
    void namesTheSettingAndTheRuleAndSaysHowToFixIt() {
        AdminBootstrapException cause =
                new AdminBootstrapException("COOKNOTE_ADMIN_BOOTSTRAP_PASSWORD", "Use at least 8 characters.");

        FailureAnalysis analysis =
                new AdminBootstrapFailureAnalyzer().analyze(new IllegalStateException("startup", cause));

        assertThat(analysis.getDescription())
                .contains("COOKNOTE_ADMIN_BOOTSTRAP_PASSWORD")
                .contains("Use at least 8 characters.");
        assertThat(analysis.getAction()).contains(".env").contains("COOKNOTE_ADMIN_BOOTSTRAP_ENABLED");
        assertThat(analysis.getCause()).isSameAs(cause);
    }

    @Test
    void isRegisteredWithSpringBoot() {
        // Spring Boot's own analyzers need arguments that are not available here, so they are passed over.
        var analyzers = SpringFactoriesLoader.forDefaultResourceLocation()
                .load(FailureAnalyzer.class, SpringFactoriesLoader.FailureHandler.handleMessage((message, ex) -> {}));

        assertThat(analyzers).anyMatch(AdminBootstrapFailureAnalyzer.class::isInstance);
    }

    @Test
    void theSettingsNeverPrintThePassword() {
        assertThat(new AdminBootstrapProperties(true, "keeper_one", "first-keeper-passphrase-81").toString())
                .doesNotContain("first-keeper-passphrase-81");
    }
}
