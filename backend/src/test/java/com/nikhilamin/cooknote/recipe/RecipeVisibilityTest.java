package com.nikhilamin.cooknote.recipe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.nikhilamin.cooknote.shared.web.FieldError;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The two visibility values of the API and database (data-model.md RecipeVisibility). */
class RecipeVisibilityTest {

    @ParameterizedTest
    @ValueSource(strings = {"PRIVATE", "PUBLIC"})
    void parsesBothValues(String value) {
        List<FieldError> errors = new ArrayList<>();

        assertThat(RecipeVisibility.parse(value, errors)).isEqualTo(RecipeVisibility.valueOf(value));
        assertThat(errors).isEmpty();
    }

    @Test
    void aMissingValueIsRequired() {
        List<FieldError> errors = new ArrayList<>();

        assertThat(RecipeVisibility.parse(null, errors)).isNull();
        assertThat(errors)
                .extracting(FieldError::field, FieldError::code)
                .containsExactly(tuple("visibility", "REQUIRED"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"public", "private", "Public", "HIDDEN", "", " PUBLIC "})
    void anyOtherValueIsInvalid(String value) {
        List<FieldError> errors = new ArrayList<>();

        assertThat(RecipeVisibility.parse(value, errors)).isNull();
        assertThat(errors)
                .extracting(FieldError::field, FieldError::code)
                .containsExactly(tuple("visibility", "INVALID"));
    }
}
