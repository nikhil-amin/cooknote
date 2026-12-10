package com.nikhilamin.cooknote.recipe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.nikhilamin.cooknote.recipe.RecipeContentRules.Mode;
import com.nikhilamin.cooknote.shared.web.FieldError;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** Spec FR-022; contracts/submissions-api.md "Save field errors"; research R12. */
class RecipeContentRulesTest {

    private static final String EMOJI = "🍅";

    static RecipeContent valid() {
        return new RecipeContent(
                "Paneer curry",
                "VEG",
                List.of(
                        new RecipeContent.Ingredient("onions", "two", null),
                        new RecipeContent.Ingredient("oil", "some", null),
                        new RecipeContent.Ingredient("paneer", null, null)),
                List.of("Chop the onions.", "Heat the oil.", "Add paneer."),
                null,
                20,
                "Serves 4");
    }

    private static RecipeContent with(UnaryOperator<Builder> change) {
        return change.apply(new Builder(valid())).build();
    }

    static Stream<Arguments> invalidCases() {
        return Stream.of(
                Arguments.of("blank name", with(b -> b.name("  ")), "name", "REQUIRED"),
                Arguments.of("missing name", with(b -> b.name(null)), "name", "REQUIRED"),
                Arguments.of("long name", with(b -> b.name("x".repeat(201))), "name", "TOO_LONG"),
                Arguments.of("missing classification", with(b -> b.classification(null)), "classification", "REQUIRED"),
                Arguments.of("other classification", with(b -> b.classification("VEGAN")), "classification", "INVALID"),
                Arguments.of("no ingredients", with(b -> b.ingredients(List.of())), "ingredients", "TOO_FEW"),
                Arguments.of(
                        "101 ingredients",
                        with(b -> b.ingredients(Collections.nCopies(101, ing("salt")))),
                        "ingredients",
                        "TOO_MANY"),
                Arguments.of(
                        "blank ingredient name",
                        with(b -> b.ingredient(2, ing(" "))),
                        "ingredients[2].name",
                        "REQUIRED"),
                Arguments.of(
                        "long ingredient name",
                        with(b -> b.ingredient(1, ing("x".repeat(201)))),
                        "ingredients[1].name",
                        "TOO_LONG"),
                Arguments.of(
                        "long quantity",
                        with(b -> b.ingredient(0, new RecipeContent.Ingredient("salt", "x".repeat(101), null))),
                        "ingredients[0].quantity",
                        "TOO_LONG"),
                Arguments.of(
                        "long unit",
                        with(b -> b.ingredient(0, new RecipeContent.Ingredient("salt", null, "x".repeat(101)))),
                        "ingredients[0].unit",
                        "TOO_LONG"),
                Arguments.of("no steps", with(b -> b.steps(List.of())), "steps", "TOO_FEW"),
                Arguments.of("101 steps", with(b -> b.steps(Collections.nCopies(101, "Stir."))), "steps", "TOO_MANY"),
                Arguments.of("blank step", with(b -> b.step(1, "   ")), "steps[1]", "REQUIRED"),
                Arguments.of("long step", with(b -> b.step(0, "x".repeat(2001))), "steps[0]", "TOO_LONG"),
                Arguments.of("negative prep", with(b -> b.prep(-1)), "prepMinutes", "OUT_OF_RANGE"),
                Arguments.of("huge cook", with(b -> b.cook(10_081)), "cookMinutes", "OUT_OF_RANGE"),
                Arguments.of("long servings", with(b -> b.servings("x".repeat(101))), "servings", "TOO_LONG"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidCases")
    void saveReportsTheFieldPathAndCode(String description, RecipeContent content, String field, String code) {
        List<FieldError> errors = RecipeContentRules.validate(content, null, Mode.SAVE);

        assertThat(errors).extracting(FieldError::field, FieldError::code).containsExactly(tuple(field, code));
    }

    @Test
    void boundaryValuesPass() {
        RecipeContent content = new RecipeContent(
                "x".repeat(200),
                "NON_VEG",
                List.of(new RecipeContent.Ingredient("y".repeat(200), "q".repeat(100), "u".repeat(100))),
                List.of("s".repeat(2000)),
                0,
                10_080,
                "v".repeat(100));

        assertThat(RecipeContentRules.validate(content, null, Mode.SAVE)).isEmpty();
        assertThat(RecipeContentRules.validate(
                        with(b -> b.ingredients(Collections.nCopies(100, ing("salt")))), null, Mode.SAVE))
                .isEmpty();
    }

    @Test
    void lengthsCountCodePoints() {
        assertThat(RecipeContentRules.validate(with(b -> b.name(EMOJI.repeat(200))), null, Mode.SAVE))
                .isEmpty();
        assertThat(RecipeContentRules.validate(with(b -> b.name(EMOJI.repeat(201))), null, Mode.SAVE))
                .extracting(FieldError::code)
                .containsExactly("TOO_LONG");
    }

    @Test
    void analyzerOutputAllowsZeroIngredientsAndChecksNotes() {
        RecipeContent noIngredients = with(b -> b.ingredients(List.of()));

        assertThat(RecipeContentRules.validate(noIngredients, List.of(), Mode.ANALYZER_OUTPUT))
                .isEmpty();
        assertThat(RecipeContentRules.validate(noIngredients, Collections.nCopies(20, "n"), Mode.ANALYZER_OUTPUT))
                .isEmpty();
        assertThat(RecipeContentRules.validate(valid(), Collections.nCopies(21, "n"), Mode.ANALYZER_OUTPUT))
                .extracting(FieldError::field, FieldError::code)
                .containsExactly(tuple("notes", "TOO_MANY"));
        assertThat(RecipeContentRules.validate(valid(), List.of("ok", " "), Mode.ANALYZER_OUTPUT))
                .extracting(FieldError::field, FieldError::code)
                .containsExactly(tuple("notes[1]", "REQUIRED"));
        assertThat(RecipeContentRules.validate(valid(), List.of("x".repeat(501)), Mode.ANALYZER_OUTPUT))
                .extracting(FieldError::field, FieldError::code)
                .containsExactly(tuple("notes[0]", "TOO_LONG"));
    }

    @Test
    void normaliseTrimsAndTurnsEmptyOptionalValuesIntoNull() {
        RecipeContent raw = new RecipeContent(
                "  Paneer curry ",
                "VEG",
                List.of(new RecipeContent.Ingredient(" onions ", "  ", " two ")),
                List.of("  Chop.  "),
                null,
                null,
                "   ");

        RecipeContent normalised = RecipeContentRules.normalise(raw);

        assertThat(normalised.name()).isEqualTo("Paneer curry");
        assertThat(normalised.ingredients().getFirst()).isEqualTo(new RecipeContent.Ingredient("onions", null, "two"));
        assertThat(normalised.steps()).containsExactly("Chop.");
        assertThat(normalised.servings()).isNull();
    }

    @Test
    void errorMessagesNeverRepeatTheValue() {
        String marker = "unique-marker-" + "x".repeat(200);
        List<FieldError> errors = RecipeContentRules.validate(with(b -> b.name(marker)), null, Mode.SAVE);

        assertThat(errors).allSatisfy(error -> assertThat(error.message()).doesNotContain("unique-marker"));
    }

    private static RecipeContent.Ingredient ing(String name) {
        return new RecipeContent.Ingredient(name, null, null);
    }

    /** Copy-and-change helper for test content. */
    static final class Builder {
        private String name;
        private String classification;
        private List<RecipeContent.Ingredient> ingredients;
        private List<String> steps;
        private Integer prep;
        private Integer cook;
        private String servings;

        Builder(RecipeContent content) {
            name = content.name();
            classification = content.classification();
            ingredients = new ArrayList<>(content.ingredients());
            steps = new ArrayList<>(content.steps());
            prep = content.prepMinutes();
            cook = content.cookMinutes();
            servings = content.servings();
        }

        Builder name(String value) {
            name = value;
            return this;
        }

        Builder classification(String value) {
            classification = value;
            return this;
        }

        Builder ingredients(List<RecipeContent.Ingredient> value) {
            ingredients = new ArrayList<>(value);
            return this;
        }

        Builder ingredient(int index, RecipeContent.Ingredient value) {
            ingredients.set(index, value);
            return this;
        }

        Builder steps(List<String> value) {
            steps = new ArrayList<>(value);
            return this;
        }

        Builder step(int index, String value) {
            steps.set(index, value);
            return this;
        }

        Builder prep(Integer value) {
            prep = value;
            return this;
        }

        Builder cook(Integer value) {
            cook = value;
            return this;
        }

        Builder servings(String value) {
            servings = value;
            return this;
        }

        RecipeContent build() {
            return new RecipeContent(name, classification, ingredients, steps, prep, cook, servings);
        }
    }
}
