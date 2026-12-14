package com.nikhilamin.cooknote.submission.analysis;

import com.nikhilamin.cooknote.recipe.RecipeContentRules;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * What the simulated provider answers to a chat completion request when no answer is scripted: a
 * recipe built only from the submitted texts, or the failure a {@code #sim:} line asks for. The
 * rules are in specs/014-remove-fake-analyzer/contracts/simulated-provider.md, which the end-to-end
 * simulator follows too.
 */
public final class SimulatedRecipeAnswers {

    /** Longer than any analysis timeout in a test; closing the server cancels the wait. */
    static final Duration TIMEOUT_DELAY = Duration.ofSeconds(60);

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static final Pattern DIRECTIVE = Pattern.compile("\\s*#sim:([a-z-]+?)(-once)?\\s*");
    private static final Pattern NON_VEG = Pattern.compile(
            "(?i)(?<![\\p{L}\\p{N}])(chicken|mutton|lamb|beef|pork|fish|prawn|prawns|shrimp|egg|eggs|crab)"
                    + "(?![\\p{L}\\p{N}])");
    private static final Pattern SENTENCE_END = Pattern.compile("(?<=[.!?])\\s+|\\R");

    private static final Set<String> MODES = Set.of(
            "empty",
            "malformed",
            "wrong-format",
            "missing-fields",
            "partial",
            "rule-violation",
            "provider-error",
            "rate-limited",
            "timeout");

    /** Request bodies already answered, so that a {@code -once} line fails only the first of them. */
    private final Set<String> seen = ConcurrentHashMap.newKeySet();

    /** One text without its directive lines, and the first directive found in it. */
    private record Parsed(String text, @Nullable String mode, boolean once) {}

    public void reset() {
        seen.clear();
    }

    public StubOpenAiServer.Reply answer(String requestBody) {
        boolean firstTime = seen.add(requestBody);
        JsonNode request = JSON.readTree(requestBody);
        String model = request.path("model").asString("simulated");
        String message = lastUserMessage(request);

        Parsed title = parse(tagged(message, "title"));
        Parsed ingredients = parse(tagged(message, "ingredients"));
        Parsed method = parse(tagged(message, "method"));

        String mode = null;
        for (Parsed part : List.of(title, ingredients, method)) {
            if (part.mode() != null) {
                mode = part.once() && !firstTime ? null : part.mode();
                break;
            }
        }

        ObjectNode recipe = recipe(title.text(), ingredients.text(), method.text());
        if (mode == null) {
            return completion(requestBody, model, recipe.toString(), "stop");
        }
        return switch (mode) {
            case "empty" -> completion(requestBody, model, "", "stop");
            case "malformed" ->
                completion(requestBody, model, "{\"name\": \"Simulated recipe\", \"classification\": \"VE", "stop");
            case "wrong-format" -> completion(requestBody, model, "[\"simulated\", \"array\"]", "stop");
            case "missing-fields" -> {
                recipe.remove("steps");
                yield completion(requestBody, model, recipe.toString(), "stop");
            }
            case "partial" -> completion(requestBody, model, recipe.toString(), "length");
            case "rule-violation" -> {
                recipe.put("prepMinutes", -5);
                yield completion(requestBody, model, recipe.toString(), "stop");
            }
            case "provider-error" -> failure(500);
            case "rate-limited" -> failure(429);
            case "timeout" ->
                completion(requestBody, model, recipe.toString(), "stop").after(TIMEOUT_DELAY);
            default -> throw new IllegalStateException("Unhandled mode " + mode);
        };
    }

    private static String lastUserMessage(JsonNode request) {
        String text = "";
        for (JsonNode message : request.path("messages")) {
            if (!"user".equals(message.path("role").asString(""))) {
                continue;
            }
            JsonNode content = message.path("content");
            if (content.isString()) {
                text = content.stringValue();
            } else {
                StringBuilder parts = new StringBuilder();
                content.forEach(part -> parts.append(part.path("text").asString("")));
                text = parts.toString();
            }
        }
        return text;
    }

    /** The text between the tags the live analyzer writes, with its escaping undone. */
    private static String tagged(String message, String tag) {
        String open = "<" + tag + ">";
        int start = message.indexOf(open);
        if (start < 0) {
            return "";
        }
        int end = message.indexOf("</" + tag + ">", start + open.length());
        if (end < 0) {
            return "";
        }
        return message.substring(start + open.length(), end).replace("<\\/", "</");
    }

    private static Parsed parse(String text) {
        List<String> kept = new ArrayList<>();
        String mode = null;
        boolean once = false;
        for (String line : text.split("\\R", -1)) {
            Matcher directive = DIRECTIVE.matcher(line);
            if (directive.matches() && MODES.contains(directive.group(1))) {
                if (mode == null) {
                    mode = directive.group(1);
                    once = directive.group(2) != null;
                }
            } else {
                kept.add(line);
            }
        }
        return new Parsed(String.join("\n", kept), mode, once);
    }

    private static ObjectNode recipe(String title, String ingredients, String method) {
        String name = shortened(title.isBlank() ? "Untitled recipe" : title.strip(), RecipeContentRules.NAME_MAX);
        List<String> ingredientLines = ingredients
                .lines()
                .map(String::strip)
                .filter(line -> !line.isEmpty())
                .limit(RecipeContentRules.INGREDIENTS_MAX)
                .map(line -> shortened(line, RecipeContentRules.INGREDIENT_NAME_MAX))
                .toList();
        List<String> steps = SENTENCE_END
                .splitAsStream(method)
                .map(String::strip)
                .filter(step -> !step.isEmpty())
                .limit(RecipeContentRules.STEPS_MAX)
                .map(step -> shortened(step, RecipeContentRules.STEP_MAX))
                .toList();
        if (steps.isEmpty()) {
            steps = List.of(name);
        }

        // Members in the order of the analyzer output schema.
        ObjectNode recipe = JSON.createObjectNode();
        recipe.put("name", name);
        recipe.put(
                "classification",
                ingredientLines.stream().anyMatch(line -> NON_VEG.matcher(line).find()) ? "NON_VEG" : "VEG");
        var list = recipe.putArray("ingredients");
        for (String line : ingredientLines) {
            ObjectNode ingredient = list.addObject();
            ingredient.put("name", line);
            ingredient.putNull("quantity");
            ingredient.putNull("unit");
        }
        steps.forEach(recipe.putArray("steps")::add);
        recipe.putNull("prepMinutes");
        recipe.putNull("cookMinutes");
        recipe.putNull("servings");
        return recipe;
    }

    private static String shortened(String text, int max) {
        return text.codePointCount(0, text.length()) <= max
                ? text
                : text.substring(0, text.offsetByCodePoints(0, max)).strip();
    }

    private static StubOpenAiServer.Reply failure(int status) {
        return new StubOpenAiServer.Reply(status, "{\"error\":{\"message\":\"simulated\"}}", Duration.ZERO);
    }

    private static StubOpenAiServer.Reply completion(
            String requestBody, String model, String content, String finishReason) {
        int promptTokens = (requestBody.length() + 3) / 4;
        int completionTokens = (content.length() + 3) / 4;
        ObjectNode body = JSON.createObjectNode();
        body.put("id", "chatcmpl-simulated");
        body.put("object", "chat.completion");
        body.put("created", 1);
        body.put("model", model);
        ObjectNode choice = body.putArray("choices").addObject();
        choice.put("index", 0);
        choice.put("finish_reason", finishReason);
        ObjectNode message = choice.putObject("message");
        message.put("role", "assistant");
        message.put("content", content);
        ObjectNode usage = body.putObject("usage");
        usage.put("prompt_tokens", promptTokens);
        usage.put("completion_tokens", completionTokens);
        usage.put("total_tokens", promptTokens + completionTokens);
        return new StubOpenAiServer.Reply(200, body.toString(), Duration.ZERO);
    }
}
