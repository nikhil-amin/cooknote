package com.nikhilamin.cooknote.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

/** contracts/admin-api.md "Settings": the retry limit. */
class AdminPropertiesTest {

    private static AdminProperties bind(Map<String, String> values) {
        return new Binder(new MapConfigurationPropertySource(values))
                .bindOrCreate("cooknote.admin", AdminProperties.class);
    }

    @Test
    void theLimitDefaultsToThirtyPerMinute() {
        assertThat(bind(Map.of()).retryLimitPerMinute()).isEqualTo(30);
    }

    @Test
    void theLimitCanBeSet() {
        assertThat(bind(Map.of("cooknote.admin.retry-limit-per-minute", "1")).retryLimitPerMinute())
                .isEqualTo(1);
    }

    @Test
    void aLimitBelowOneStopsStartupNamingTheSetting() {
        assertThatThrownBy(() -> bind(Map.of("cooknote.admin.retry-limit-per-minute", "0")))
                .isInstanceOf(BindException.class)
                .rootCause()
                .hasMessageContaining("COOKNOTE_ADMIN_RETRY_LIMIT_PER_MINUTE");
    }
}
