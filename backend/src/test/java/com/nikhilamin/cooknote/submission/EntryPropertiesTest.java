package com.nikhilamin.cooknote.submission;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

/** 012 contracts/configuration.md: the total character limit of an entry. */
class EntryPropertiesTest {

    private static EntryProperties bind(int max) {
        return new Binder(new MapConfigurationPropertySource(
                        Map.of("cooknote.entry.max-characters", Integer.toString(max))))
                .bind("cooknote.entry", EntryProperties.class)
                .get();
    }

    @ParameterizedTest
    @ValueSource(ints = {1_000, 12_000, 15_200})
    void allowsTheRange(int max) {
        assertThat(bind(max).maxCharacters()).isEqualTo(max);
    }

    @ParameterizedTest
    @ValueSource(ints = {999, 15_201})
    void refusesOutsideItNamingTheSetting(int max) {
        assertThatThrownBy(() -> bind(max)).rootCause().hasMessageContaining("COOKNOTE_ENTRY_MAX_CHARACTERS");
    }

    @Test
    void theUpperBoundIsTheSumOfTheFieldLimits() {
        assertThat(EntryRules.TITLE_MAX + EntryRules.INGREDIENTS_MAX + EntryRules.METHOD_MAX)
                .isEqualTo(15_200);
    }
}
