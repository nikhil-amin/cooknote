package com.nikhilamin.cooknote.shared.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

/** FR-019, OD-04, contracts/configuration.md Rules. */
class SessionPropertiesTest {

    @Test
    void defaultsBind() {
        SessionProperties properties = bind(Map.of(
                "cooknote.session.idle-timeout", "24h",
                "cooknote.session.absolute-timeout", "14d"));

        assertThat(properties.idleTimeout()).isEqualTo(Duration.ofHours(24));
        assertThat(properties.absoluteTimeout()).isEqualTo(Duration.ofDays(14));
    }

    @Test
    void equalTimeoutsAreAllowed() {
        SessionProperties properties = bind(Map.of(
                "cooknote.session.idle-timeout", "1h",
                "cooknote.session.absolute-timeout", "1h"));

        assertThat(properties.absoluteTimeout()).isEqualTo(Duration.ofHours(1));
    }

    @Test
    void absoluteShorterThanIdleFailsNamingBothSettings() {
        assertThatThrownBy(() -> bind(Map.of(
                        "cooknote.session.idle-timeout", "24h",
                        "cooknote.session.absolute-timeout", "1h")))
                .isInstanceOf(BindException.class)
                .rootCause()
                .hasMessageContaining("COOKNOTE_SESSION_ABSOLUTE_TIMEOUT")
                .hasMessageContaining("COOKNOTE_SESSION_IDLE_TIMEOUT");
    }

    @Test
    void zeroTimeoutFails() {
        assertThatThrownBy(() -> bind(Map.of(
                        "cooknote.session.idle-timeout", "0s",
                        "cooknote.session.absolute-timeout", "14d")))
                .isInstanceOf(BindException.class)
                .rootCause()
                .hasMessageContaining("COOKNOTE_SESSION_IDLE_TIMEOUT");
    }

    private static SessionProperties bind(Map<String, String> values) {
        return new Binder(new MapConfigurationPropertySource(values))
                .bind("cooknote.session", SessionProperties.class)
                .get();
    }
}
