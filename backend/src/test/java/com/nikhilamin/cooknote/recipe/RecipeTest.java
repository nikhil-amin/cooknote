package com.nikhilamin.cooknote.recipe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The recipe entity: derived total time (BR-09, SC-004) and full replacement on edit (FR-009). */
class RecipeTest {

    private static final Instant CREATED = Instant.parse("2026-12-01T10:00:00Z");

    private static RecipeContent content(Integer prep, Integer cook) {
        return new RecipeContent(
                "Dal",
                "VEG",
                List.of(
                        new RecipeContent.Ingredient("dal", "1", "cup"),
                        new RecipeContent.Ingredient("salt", null, null)),
                List.of("Wash.", "Boil."),
                prep,
                cook,
                "Serves 2");
    }

    @ParameterizedTest(name = "prep {0} + cook {1} = {2}")
    @CsvSource(
            nullValues = "null",
            value = {
                "10, 20, 30",
                "0, 20, 20",
                "0, 0, 0",
                "10, null, null",
                "0, null, null",
                "null, 20, null",
                "null, 0, null",
                "null, null, null"
            })
    void totalTimeNeedsBothValues(Integer prep, Integer cook, Integer total) {
        Recipe recipe =
                Recipe.create(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), content(prep, cook), CREATED);

        assertThat(recipe.totalMinutes()).isEqualTo(total);
    }

    @Test
    void updateReplacesEveryEditableValueAndKeepsIdentity() {
        UUID owner = UUID.randomUUID();
        UUID submission = UUID.randomUUID();
        Recipe recipe = Recipe.create(UUID.randomUUID(), owner, submission, content(10, 20), CREATED);
        UUID id = recipe.getId();
        Instant later = CREATED.plusSeconds(3600);

        recipe.update(
                new RecipeContent(
                        "Chicken curry",
                        "NON_VEG",
                        List.of(new RecipeContent.Ingredient("chicken", "500", "g")),
                        List.of("Marinate.", "Fry.", "Simmer."),
                        null,
                        45,
                        null),
                later);

        assertThat(recipe.getName()).isEqualTo("Chicken curry");
        assertThat(recipe.getClassification()).isEqualTo("NON_VEG");
        assertThat(recipe.getIngredients())
                .extracting(RecipeIngredient::getName, RecipeIngredient::getQuantity, RecipeIngredient::getUnit)
                .containsExactly(tuple("chicken", "500", "g"));
        assertThat(recipe.getSteps()).containsExactly("Marinate.", "Fry.", "Simmer.");
        assertThat(recipe.getPrepMinutes()).isNull();
        assertThat(recipe.getCookMinutes()).isEqualTo(45);
        assertThat(recipe.getServings()).isNull();
        assertThat(recipe.getUpdatedAt()).isEqualTo(later);
        assertThat(recipe.getId()).isEqualTo(id);
        assertThat(recipe.getOwnerId()).isEqualTo(owner);
        assertThat(recipe.getSourceSubmissionId()).isEqualTo(submission);
        assertThat(recipe.getCreatedAt()).isEqualTo(CREATED);
    }
}
