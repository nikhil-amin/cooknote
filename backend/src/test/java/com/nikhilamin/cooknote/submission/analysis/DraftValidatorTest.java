package com.nikhilamin.cooknote.submission.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.submission.analysis.DraftValidator.Result;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/** FR-012, SC-007, research R7, contracts/analyzer-contract.md "Validation outcome". */
class DraftValidatorTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    /** User content in every string value; failure details must never contain it. */
    private static final String SECRET = "zq-secret-content";

    static ObjectNode valid() {
        ObjectNode root = JSON.createObjectNode();
        root.put("name", "Paneer curry " + SECRET);
        root.put("classification", "VEG");
        ArrayNode ingredients = root.putArray("ingredients");
        ObjectNode onion = ingredients.addObject();
        onion.put("name", "onions " + SECRET);
        onion.put("quantity", "two " + SECRET);
        onion.putNull("unit");
        root.putArray("steps").add("Chop the onions " + SECRET);
        root.putNull("prepMinutes");
        root.put("cookMinutes", 20);
        root.put("servings", "Serves 4 " + SECRET);
        root.putArray("notes").add("No quantity given " + SECRET);
        return root;
    }

    private static String mutate(Consumer<ObjectNode> change) {
        ObjectNode root = valid();
        change.accept(root);
        return JSON.writeValueAsString(root);
    }

    @Test
    void validObjectYieldsAnEqualDraft() {
        Result result = DraftValidator.validate(JSON.writeValueAsString(valid()));

        assertThat(result).isInstanceOf(Result.Valid.class);
        Draft draft = ((Result.Valid) result).draft();
        assertThat(draft.name()).isEqualTo("Paneer curry " + SECRET);
        assertThat(draft.ingredients())
                .containsExactly(new Draft.Ingredient("onions " + SECRET, "two " + SECRET, null));
        assertThat(draft.cookMinutes()).isEqualTo(20);
        assertThat(draft.prepMinutes()).isNull();
        assertThat(JSON.readTree(DraftValidator.toJson(draft))).isEqualTo(valid());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "\n\t"})
    void emptyResponse(String body) {
        assertInvalid(body, FailureCategory.EMPTY_RESPONSE, "");
        assertThat(DraftValidator.validate(null))
                .isEqualTo(new Result.Invalid(FailureCategory.EMPTY_RESPONSE, "empty response"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"not json", "{\"name\": \"Paneer", "{\"name\": 1,}", "{} {}", "{\"a\":1,\"a\":2}"})
    void malformedOutput(String body) {
        assertInvalid(body, FailureCategory.MALFORMED_OUTPUT, "");
    }

    @ParameterizedTest
    @ValueSource(strings = {"[1, 2]", "\"a string\"", "42", "true", "null"})
    void unexpectedFormat(String body) {
        assertInvalid(body, FailureCategory.UNEXPECTED_FORMAT, "top level");
    }

    static Stream<Arguments> schemaViolations() {
        return Stream.of(
                Arguments.of("missing name", mutate(r -> r.remove("name")), "name"),
                Arguments.of("missing classification", mutate(r -> r.remove("classification")), "classification"),
                Arguments.of("missing ingredients", mutate(r -> r.remove("ingredients")), "ingredients"),
                Arguments.of("missing steps", mutate(r -> r.remove("steps")), "steps"),
                Arguments.of("missing prepMinutes", mutate(r -> r.remove("prepMinutes")), "prepMinutes"),
                Arguments.of("missing cookMinutes", mutate(r -> r.remove("cookMinutes")), "cookMinutes"),
                Arguments.of("missing servings", mutate(r -> r.remove("servings")), "servings"),
                Arguments.of("missing notes", mutate(r -> r.remove("notes")), "notes"),
                Arguments.of(
                        "missing ingredient unit",
                        mutate(r -> ((ObjectNode) r.get("ingredients").get(0)).remove("unit")),
                        "ingredients[0].unit"),
                Arguments.of("unknown top-level member", mutate(r -> r.put("rating", 5)), "(unknown member)"),
                Arguments.of(
                        "unknown ingredient member",
                        mutate(r -> ((ObjectNode) r.get("ingredients").get(0)).put("notes", "x")),
                        "ingredients[0]."),
                Arguments.of("name not a string", mutate(r -> r.put("name", 5)), "name"),
                Arguments.of("name null", mutate(r -> r.putNull("name")), "name"),
                Arguments.of(
                        "ingredients not an array",
                        mutate(r -> r.put("ingredients", "onions " + SECRET)),
                        "ingredients"),
                Arguments.of(
                        "ingredient not an object",
                        mutate(r -> r.putArray("ingredients").add("onions " + SECRET)),
                        "ingredients[0]"),
                Arguments.of(
                        "quantity a number",
                        mutate(r -> ((ObjectNode) r.get("ingredients").get(0)).put("quantity", 2)),
                        "ingredients[0].quantity"),
                Arguments.of(
                        "step not a string", mutate(r -> r.putArray("steps").add(1)), "steps[0]"),
                Arguments.of("minutes as a string", mutate(r -> r.put("cookMinutes", "20")), "cookMinutes"),
                Arguments.of(
                        "fractional minutes",
                        "{\"name\":\"n\",\"classification\":\"VEG\",\"ingredients\":[],\"steps\":[\"s\"],"
                                + "\"prepMinutes\":10.0,\"cookMinutes\":null,\"servings\":null,\"notes\":[]}",
                        "prepMinutes"),
                Arguments.of("notes not an array", mutate(r -> r.put("notes", "x")), "notes"),
                Arguments.of("partial response", "{\"name\": \"Paneer " + SECRET + "\"}", "steps"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("schemaViolations")
    void schemaViolation(String description, String body, String path) {
        assertInvalid(body, FailureCategory.SCHEMA_VIOLATION, path);
    }

    static Stream<Arguments> ruleViolations() {
        return Stream.of(
                Arguments.of(
                        "classification VEGAN",
                        mutate(r -> r.put("classification", "VEGAN")),
                        "classification: INVALID"),
                Arguments.of("blank name", mutate(r -> r.put("name", "  ")), "name: REQUIRED"),
                Arguments.of("long name", mutate(r -> r.put("name", SECRET + "x".repeat(200))), "name: TOO_LONG"),
                Arguments.of(
                        "blank ingredient name",
                        mutate(r -> ((ObjectNode) r.get("ingredients").get(0)).put("name", " ")),
                        "ingredients[0].name: REQUIRED"),
                Arguments.of(
                        "long quantity",
                        mutate(r ->
                                ((ObjectNode) r.get("ingredients").get(0)).put("quantity", SECRET + "x".repeat(100))),
                        "ingredients[0].quantity: TOO_LONG"),
                Arguments.of(
                        "long unit",
                        mutate(r -> ((ObjectNode) r.get("ingredients").get(0)).put("unit", SECRET + "x".repeat(100))),
                        "ingredients[0].unit: TOO_LONG"),
                Arguments.of(
                        "101 ingredients",
                        mutate(r -> {
                            ArrayNode list = r.putArray("ingredients");
                            for (int i = 0; i < 101; i++) {
                                ObjectNode item = list.addObject();
                                item.put("name", "salt");
                                item.putNull("quantity");
                                item.putNull("unit");
                            }
                        }),
                        "ingredients: TOO_MANY"),
                Arguments.of("no steps", mutate(r -> r.putArray("steps")), "steps: TOO_FEW"),
                Arguments.of("blank step", mutate(r -> r.putArray("steps").add(" ")), "steps[0]: REQUIRED"),
                Arguments.of(
                        "long step",
                        mutate(r -> r.putArray("steps").add(SECRET + "x".repeat(2000))),
                        "steps[0]: TOO_LONG"),
                Arguments.of(
                        "101 steps",
                        mutate(r -> {
                            ArrayNode list = r.putArray("steps");
                            for (int i = 0; i < 101; i++) {
                                list.add("Stir.");
                            }
                        }),
                        "steps: TOO_MANY"),
                Arguments.of("negative minutes", mutate(r -> r.put("prepMinutes", -5)), "prepMinutes: OUT_OF_RANGE"),
                Arguments.of(
                        "minutes above a week", mutate(r -> r.put("cookMinutes", 10_081)), "cookMinutes: OUT_OF_RANGE"),
                Arguments.of(
                        "minutes beyond int",
                        mutate(r -> r.put("cookMinutes", 99_999_999_999L)),
                        "cookMinutes: OUT_OF_RANGE"),
                Arguments.of(
                        "long servings",
                        mutate(r -> r.put("servings", SECRET + "x".repeat(100))),
                        "servings: TOO_LONG"),
                Arguments.of(
                        "21 notes",
                        mutate(r -> {
                            ArrayNode list = r.putArray("notes");
                            for (int i = 0; i < 21; i++) {
                                list.add("note");
                            }
                        }),
                        "notes: TOO_MANY"),
                Arguments.of("blank note", mutate(r -> r.putArray("notes").add("")), "notes[0]: REQUIRED"),
                Arguments.of(
                        "long note",
                        mutate(r -> r.putArray("notes").add(SECRET + "x".repeat(500))),
                        "notes[0]: TOO_LONG"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("ruleViolations")
    void ruleViolation(String description, String body, String detail) {
        assertInvalid(body, FailureCategory.RULE_VIOLATION, detail);
    }

    @Test
    void zeroIngredientsIsValidAnalyzerOutput() {
        assertThat(DraftValidator.validate(mutate(r -> r.putArray("ingredients"))))
                .isInstanceOf(Result.Valid.class);
    }

    @Test
    void storedDraftRoundTrips() {
        Draft draft = new Draft(
                "Dal",
                "VEG",
                List.of(new Draft.Ingredient("toor dal", "1", "cup")),
                List.of("Cook."),
                5,
                null,
                null,
                List.of());

        assertThat(DraftValidator.fromStoredJson(DraftValidator.toJson(draft))).isEqualTo(draft);
    }

    private static void assertInvalid(String body, FailureCategory category, String detailPart) {
        Result result = DraftValidator.validate(body);

        assertThat(result).isInstanceOf(Result.Invalid.class);
        Result.Invalid invalid = (Result.Invalid) result;
        assertThat(invalid.category()).isEqualTo(category);
        assertThat(invalid.detail()).contains(detailPart).doesNotContain(SECRET).hasSizeLessThanOrEqualTo(1000);
    }
}
