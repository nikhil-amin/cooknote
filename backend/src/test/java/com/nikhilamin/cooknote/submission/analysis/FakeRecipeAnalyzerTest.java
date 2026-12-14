package com.nikhilamin.cooknote.submission.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.json.JsonMapper;

/**
 * The fake analyzer against the reference set (SC-006, FR-010, research R10) and focused cases for
 * spec US1 scenarios 3–6. Every output must pass the same validation as a real provider's.
 */
class FakeRecipeAnalyzerTest {

    private static final Path REFERENCE = Path.of("src/test/resources/submission/fake-analyzer/reference");
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Pattern EXPLICIT_AMOUNT = Pattern.compile(
            "\\b(\\d+|one|two|three|four|five|six|seven|eight|nine|ten|fifteen|twenty|thirty|half an?|an?)\\s*"
                    + "(hours?|hrs?|minutes?|mins?)\\b",
            Pattern.CASE_INSENSITIVE);

    private final FakeRecipeAnalyzer analyzer = new FakeRecipeAnalyzer(WordLists.load(), false);

    static Stream<String> referenceCases() throws IOException {
        try (Stream<Path> files = Files.list(REFERENCE)) {
            return files
                    .map(file -> file.getFileName().toString())
                    .filter(name -> name.endsWith(".txt"))
                    .map(name -> name.substring(0, name.length() - ".txt".length()))
                    .sorted()
                    .toList()
                    .stream();
        }
    }

    // 012: what the fake reports about itself and each answer (contracts/analyzer-contract.md).
    @Test
    void reportsItselfAsFakeAndUsesNothing() {
        AnalyzerResult result = analyzer.analyze(new AnalysisRequest("Dal", "1 cup dal", "Boil the dal.", 1));

        assertThat(analyzer.info()).isEqualTo(new AnalyzerInfo("fake", "fake", "fake"));
        assertThat(((AnalyzerResult.RawOutput) result).usage()).isEqualTo(new Usage("fake", "fake", 0, 0, false));
    }

    @Test
    void aSimulatedFailureAlsoUsesNothing() {
        var simulating = new FakeRecipeAnalyzer(WordLists.load(), true);

        AnalyzerResult result =
                simulating.analyze(new AnalysisRequest("Dal", "1 cup dal", "Boil.\n#fake:rate-limited", 1));

        assertThat(((AnalyzerResult.ProviderFailure) result).usage()).isEqualTo(new Usage("fake", "fake", 0, 0, false));
    }

    @Test
    void referenceSetHasAtLeastTenCases() throws IOException {
        assertThat(referenceCases().count()).isGreaterThanOrEqualTo(10);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("referenceCases")
    void outputIsValidAndMatchesTheExpectedDraft(String name) throws IOException {
        String body = analyse(read(name + ".txt"));

        assertThat(DraftValidator.validate(body)).isInstanceOf(DraftValidator.Result.Valid.class);
        assertThat(JSON.readTree(body)).isEqualTo(JSON.readTree(read(name + ".expected.json")));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("referenceCases")
    void neverInventsIngredientsQuantitiesOrDurations(String name) throws IOException {
        String text = read(name + ".txt");
        String lower = text.toLowerCase(Locale.ROOT);
        Draft draft = draft(text);

        for (Draft.Ingredient ingredient : draft.ingredients()) {
            assertThat(lower)
                    .as("ingredient name occurs in the text")
                    .contains(ingredient.name().toLowerCase(Locale.ROOT));
            if (ingredient.quantity() != null) {
                assertThat(text).as("quantity copied verbatim").contains(ingredient.quantity());
            }
            if (ingredient.unit() != null) {
                assertThat(text).as("unit copied verbatim").contains(ingredient.unit());
            }
        }
        boolean explicitAmount = EXPLICIT_AMOUNT.matcher(text).find();
        if (!explicitAmount) {
            assertThat(draft.prepMinutes()).isNull();
            assertThat(draft.cookMinutes()).isNull();
        }
        if (draft.servings() != null) {
            assertThat(text).contains(draft.servings());
        }
    }

    @Test
    void sameTextGivesIdenticalOutput() throws IOException {
        String text = read("01-fr-ai-01-example.txt");

        assertThat(analyse(text)).isEqualTo(analyse(text));
        assertThat(analyzer.analyze(legacy(text, 2))).isEqualTo(analyzer.analyze(legacy(text, 2)));
    }

    @Test
    void frAi01ExampleMatchesSpecScenario3() throws IOException {
        Draft draft = draft(read("01-fr-ai-01-example.txt"));

        assertThat(draft.ingredients())
                .extracting(Draft.Ingredient::name)
                .containsExactly(
                        "onions",
                        "tomatoes",
                        "oil",
                        "mustard seeds",
                        "curry leaves",
                        "turmeric",
                        "chilli powder",
                        "salt",
                        "paneer");
        assertThat(draft.ingredients().get(0).quantity()).isEqualTo("two");
        assertThat(draft.ingredients().get(1).quantity()).isEqualTo("three");
        assertThat(draft.ingredients().get(2).quantity()).isEqualTo("some");
        assertThat(draft.steps()).hasSize(6).first().asString().startsWith("I take two onions");
        assertThat(draft.prepMinutes()).isNull();
        assertThat(draft.cookMinutes()).isNull();
        assertThat(draft.classification()).isEqualTo("VEG");
    }

    @Test
    void onlyStatedCookingTimeIsFilledIn() {
        Draft draft = draft("Rinse the rice. Cook the rice for 10 minutes.");

        assertThat(draft.cookMinutes()).isEqualTo(10);
        assertThat(draft.prepMinutes()).isNull();
    }

    @Test
    void marinationIsNotPreparationTime() {
        Draft draft = draft("Marinate the paneer for 2 hours. Grill it for 10 minutes.");

        assertThat(draft.prepMinutes()).isNull();
        assertThat(draft.cookMinutes()).isEqualTo(10);
    }

    @Test
    void informalMeasuresAreKeptAsWritten() {
        Draft draft = draft("Add a little oil, a handful of peanuts, lemon-sized tamarind, half a coconut and"
                + " salt as required. Heat it.");

        assertThat(draft.ingredients())
                .extracting(i -> i.name() + "|" + i.quantity() + "|" + i.unit())
                .containsExactly(
                        "oil|a little|null",
                        "peanuts|a handful|null",
                        "tamarind|null|lemon-sized",
                        "coconut|half a|null",
                        "salt|as required|null");
    }

    @Test
    void ingredientWithoutQuantityStaysWithoutOne() {
        Draft draft = draft("Add salt. Stir well.");

        assertThat(draft.ingredients()).containsExactly(new Draft.Ingredient("salt", null, null));
    }

    @Test
    void vagueCookingStepLeavesCookingTimeUnspecified() {
        Draft draft = draft("Fry the onions until golden. Boil for 5 minutes.");

        assertThat(draft.cookMinutes()).isNull();
    }

    @Test
    void nonVegWordsMakeItNonVeg() {
        assertThat(draft("Fry the chicken for 10 minutes.").classification()).isEqualTo("NON_VEG");
        assertThat(draft("Fry the prawns for 5 minutes.").classification()).isEqualTo("NON_VEG");
        assertThat(draft("Fry the eggplant for 5 minutes.").classification()).isEqualTo("VEG");
    }

    @Test
    void theNameIsTheTitleAndStepsComeFromTheMethodOnly() {
        Draft draft = draft("  Weekday dal  ", "1 cup toor dal", "Chicken Curry\nBoil for 10 minutes.");

        assertThat(draft.name()).isEqualTo("Weekday dal");
        assertThat(draft.steps()).containsExactly("Chicken Curry", "Boil for 10 minutes.");
        assertThat(draft.cookMinutes()).isEqualTo(10);
    }

    @Test
    void eachNonBlankIngredientLineIsOneIngredient() {
        String lines = """
                2 onions
                1 1/2 cups of basmati rice

                - 200g paneer
                a little oil
                half a coconut
                pinch of hing
                Salt, to taste
                1. 4 cloves of garlic
                Grandma's spice mix
                2 cloves
                """;

        assertThat(draft("Pulao", lines, "Cook.").ingredients())
                .extracting(i -> i.name() + "|" + i.quantity() + "|" + i.unit())
                .containsExactly(
                        "onions|2|null",
                        "basmati rice|1 1/2|cups",
                        "paneer|200|g",
                        "oil|a little|null",
                        "coconut|half a|null",
                        "hing|null|pinch",
                        "Salt|to taste|null",
                        "garlic|4|cloves",
                        "Grandma's spice mix|null|null",
                        "cloves|2|null");
    }

    @Test
    void theMethodDoesNotAddIngredientsWhenTheyAreListed() {
        assertThat(draft("Toast", "2 slices bread", "Butter with ghee and salt.")
                        .ingredients())
                .hasSize(1);
    }

    @Test
    void classificationReadsAllThreeTexts() {
        assertThat(draft("Chicken curry", "1 onion", "Cook.").classification()).isEqualTo("NON_VEG");
        assertThat(draft("Curry", "500g prawns", "Cook.").classification()).isEqualTo("NON_VEG");
        assertThat(draft("Curry", "1 onion", "Add the fish and cook.").classification())
                .isEqualTo("NON_VEG");
        assertThat(draft("Curry", "1 onion", "Cook.").classification()).isEqualTo("VEG");
    }

    @Test
    void theOutputHasNoNotesAndIsValid() {
        String body = analyse(new AnalysisRequest("Dal", "dal", "Boil.", 1));

        assertThat(JSON.readTree(body).has("notes")).isFalse();
        assertThat(DraftValidator.validate(body)).isInstanceOf(DraftValidator.Result.Valid.class);
    }

    /** An entry from before feature 010 has one text and no title or ingredients. */
    private static AnalysisRequest legacy(String text, int attempt) {
        return new AnalysisRequest(null, null, text, attempt);
    }

    private Draft draft(String text) {
        return parse(analyse(text));
    }

    private Draft draft(String title, String ingredients, String method) {
        return parse(analyse(new AnalysisRequest(title, ingredients, method, 1)));
    }

    private static Draft parse(String body) {
        DraftValidator.Result result = DraftValidator.validate(body);
        assertThat(result).isInstanceOf(DraftValidator.Result.Valid.class);
        return ((DraftValidator.Result.Valid) result).draft();
    }

    private String analyse(String text) {
        return analyse(legacy(text, 1));
    }

    private String analyse(AnalysisRequest request) {
        AnalyzerResult result = analyzer.analyze(request);
        assertThat(result).isInstanceOf(AnalyzerResult.RawOutput.class);
        return ((AnalyzerResult.RawOutput) result).body();
    }

    private static String read(String file) throws IOException {
        return Files.readString(REFERENCE.resolve(file), StandardCharsets.UTF_8);
    }
}
