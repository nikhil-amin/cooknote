package com.nikhilamin.cooknote.submission.analysis;

import com.nikhilamin.cooknote.recipe.RecipeContentRules;
import com.nikhilamin.cooknote.shared.web.FieldError;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Turns untrusted analyzer output into a {@link Draft} or a categorised failure (FR-012, research
 * R7, contracts/analyzer-contract.md). Stages run in order and stop at the first failure: empty,
 * not JSON, not an object, schema, business rules. Failure details name the rule and field path
 * but never a value, because values are user content (FR-028).
 */
public final class DraftValidator {

    static final int DETAIL_MAX = 1000;

    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .build();

    private static final Set<String> MEMBERS =
            Set.of("name", "classification", "ingredients", "steps", "prepMinutes", "cookMinutes", "servings", "notes");
    private static final Set<String> INGREDIENT_MEMBERS = Set.of("name", "quantity", "unit");

    private DraftValidator() {}

    /** Outcome of a validation. */
    public sealed interface Result {
        record Valid(Draft draft) implements Result {}

        record Invalid(FailureCategory category, String detail) implements Result {}
    }

    public static Result validate(@Nullable String body) {
        if (body == null || body.isBlank()) {
            return new Result.Invalid(FailureCategory.EMPTY_RESPONSE, "empty response");
        }
        JsonNode root;
        try {
            root = JSON.readTree(body);
        } catch (JacksonException ex) {
            return new Result.Invalid(FailureCategory.MALFORMED_OUTPUT, "not parseable as JSON");
        }
        if (root == null || root.isMissingNode()) {
            return new Result.Invalid(FailureCategory.MALFORMED_OUTPUT, "not parseable as JSON");
        }
        if (!root.isObject()) {
            return new Result.Invalid(FailureCategory.UNEXPECTED_FORMAT, "top level is " + typeName(root));
        }

        List<String> schemaProblems = new ArrayList<>();
        Draft draft = readDraft((ObjectNode) root, schemaProblems);
        if (!schemaProblems.isEmpty()) {
            return new Result.Invalid(FailureCategory.SCHEMA_VIOLATION, detail(schemaProblems));
        }

        List<FieldError> ruleProblems = RecipeContentRules.validate(
                draft.toRecipeContent(), draft.notes(), RecipeContentRules.Mode.ANALYZER_OUTPUT);
        if (!ruleProblems.isEmpty()) {
            return new Result.Invalid(
                    FailureCategory.RULE_VIOLATION,
                    detail(ruleProblems.stream()
                            .map(error -> error.field() + ": " + error.code())
                            .toList()));
        }
        return new Result.Valid(draft);
    }

    /** Reads a draft stored by {@link #toJson}; it was validated before it was stored. */
    public static Draft fromStoredJson(String json) {
        Result result = validate(json);
        if (result instanceof Result.Valid(Draft draft)) {
            return draft;
        }
        throw new IllegalStateException("Stored draft is not valid: " + ((Result.Invalid) result).category());
    }

    /** Canonical JSON for {@code submission.draft}, members in schema order. */
    public static String toJson(Draft draft) {
        ObjectNode root = JSON.createObjectNode();
        root.put("name", draft.name());
        root.put("classification", draft.classification());
        ArrayNode ingredients = root.putArray("ingredients");
        for (Draft.Ingredient ingredient : draft.ingredients()) {
            ObjectNode node = ingredients.addObject();
            node.put("name", ingredient.name());
            node.put("quantity", ingredient.quantity());
            node.put("unit", ingredient.unit());
        }
        ArrayNode steps = root.putArray("steps");
        draft.steps().forEach(steps::add);
        root.put("prepMinutes", draft.prepMinutes());
        root.put("cookMinutes", draft.cookMinutes());
        root.put("servings", draft.servings());
        ArrayNode notes = root.putArray("notes");
        draft.notes().forEach(notes::add);
        return JSON.writeValueAsString(root);
    }

    // --- Schema stage ---------------------------------------------------------------------------

    private static Draft readDraft(ObjectNode root, List<String> problems) {
        checkMembers(root, MEMBERS, "", problems);
        String name = requiredString(root, "name", "name", problems);
        String classification = requiredString(root, "classification", "classification", problems);

        List<Draft.Ingredient> ingredients = new ArrayList<>();
        JsonNode ingredientsNode = requiredArray(root, "ingredients", problems);
        if (ingredientsNode != null) {
            for (int i = 0; i < ingredientsNode.size(); i++) {
                String path = "ingredients[" + i + "]";
                JsonNode item = ingredientsNode.get(i);
                if (!item.isObject()) {
                    problems.add(path + ": expected object, got " + typeName(item));
                    continue;
                }
                checkMembers(item, INGREDIENT_MEMBERS, path + ".", problems);
                ingredients.add(new Draft.Ingredient(
                        requiredString(item, "name", path + ".name", problems),
                        nullableString(item, "quantity", path + ".quantity", problems),
                        nullableString(item, "unit", path + ".unit", problems)));
            }
        }

        List<String> steps = stringArray(root, "steps", problems);
        Integer prepMinutes = nullableInteger(root, "prepMinutes", problems);
        Integer cookMinutes = nullableInteger(root, "cookMinutes", problems);
        String servings = nullableString(root, "servings", "servings", problems);
        List<String> notes = stringArray(root, "notes", problems);

        if (!problems.isEmpty()) {
            return null;
        }
        return new Draft(name, classification, ingredients, steps, prepMinutes, cookMinutes, servings, notes);
    }

    private static void checkMembers(JsonNode node, Set<String> expected, String prefix, List<String> problems) {
        Set<String> present = new LinkedHashSet<>(node.propertyNames());
        for (String member : expected.stream().sorted().toList()) {
            if (!present.contains(member)) {
                problems.add(prefix + member + ": missing");
            }
        }
        for (String member : present) {
            if (!expected.contains(member)) {
                problems.add(prefix + "(unknown member): not allowed");
            }
        }
    }

    private static @Nullable String requiredString(JsonNode node, String member, String path, List<String> problems) {
        JsonNode value = node.get(member);
        if (value == null) {
            return null; // reported as missing
        }
        if (!value.isString()) {
            problems.add(path + ": expected string, got " + typeName(value));
            return null;
        }
        return value.stringValue();
    }

    private static @Nullable String nullableString(JsonNode node, String member, String path, List<String> problems) {
        JsonNode value = node.get(member);
        if (value == null || value.isNull()) {
            return null;
        }
        return requiredString(node, member, path, problems);
    }

    private static @Nullable JsonNode requiredArray(JsonNode node, String member, List<String> problems) {
        JsonNode value = node.get(member);
        if (value == null) {
            return null;
        }
        if (!value.isArray()) {
            problems.add(member + ": expected array, got " + typeName(value));
            return null;
        }
        return value;
    }

    private static List<String> stringArray(JsonNode node, String member, List<String> problems) {
        JsonNode array = requiredArray(node, member, problems);
        List<String> values = new ArrayList<>();
        if (array == null) {
            return values;
        }
        for (int i = 0; i < array.size(); i++) {
            JsonNode item = array.get(i);
            if (!item.isString()) {
                problems.add(member + "[" + i + "]: expected string, got " + typeName(item));
            } else {
                values.add(item.stringValue());
            }
        }
        return values;
    }

    private static @Nullable Integer nullableInteger(JsonNode node, String member, List<String> problems) {
        JsonNode value = node.get(member);
        if (value == null || value.isNull()) {
            return null;
        }
        if (!value.isIntegralNumber()) {
            problems.add(member + ": expected integer, got " + typeName(value));
            return null;
        }
        // Integers beyond int are out of the 0–10,080 range; map them to a value the rules reject.
        return value.canConvertToInt() ? value.intValue() : Integer.MAX_VALUE;
    }

    private static String typeName(JsonNode node) {
        if (node.isObject()) {
            return "object";
        }
        if (node.isArray()) {
            return "array";
        }
        if (node.isString()) {
            return "string";
        }
        if (node.isIntegralNumber()) {
            return "integer";
        }
        if (node.isNumber()) {
            return "fractional number";
        }
        if (node.isBoolean()) {
            return "boolean";
        }
        if (node.isNull()) {
            return "null";
        }
        return "other";
    }

    private static String detail(List<String> problems) {
        String joined = problems.stream().distinct().collect(Collectors.joining("; "));
        return joined.length() <= DETAIL_MAX ? joined : joined.substring(0, DETAIL_MAX - 1) + "…";
    }
}
