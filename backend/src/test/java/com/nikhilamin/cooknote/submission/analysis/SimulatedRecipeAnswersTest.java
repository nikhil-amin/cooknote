package com.nikhilamin.cooknote.submission.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 014 contracts/simulated-provider.md: the shared examples and every directive mode. */
class SimulatedRecipeAnswersTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final SimulatedRecipeAnswers answers = new SimulatedRecipeAnswers();

    private static String request(String title, String ingredients, String method) {
        String message = "<title>" + title + "</title>\n<ingredients>" + ingredients + "</ingredients>\n<method>"
                + method + "</method>";
        return JSON.writeValueAsString(Map.of(
                "model",
                "simulated",
                "messages",
                List.of(
                        Map.of("role", "system", "content", "structure the recipe #sim:provider-error"),
                        Map.of("role", "user", "content", message))));
    }

    private static JsonNode choice(StubOpenAiServer.Reply reply) {
        return JSON.readTree(reply.body()).path("choices").get(0);
    }

    private static String content(StubOpenAiServer.Reply reply) {
        return choice(reply).path("message").path("content").asString();
    }

    private static Draft draft(StubOpenAiServer.Reply reply) {
        DraftValidator.Result result = DraftValidator.validate(content(reply));
        assertThat(result).isInstanceOf(DraftValidator.Result.Valid.class);
        return ((DraftValidator.Result.Valid) result).draft();
    }

    @Test
    void buildsARecipeFromTheTextsOnly() {
        var reply =
                answers.answer(request("Paneer tomato curry", "two onions\nthree tomatoes\npaneer", "Chop. Fry well!"));

        assertThat(reply.status()).isEqualTo(200);
        assertThat(choice(reply).path("finish_reason").asString()).isEqualTo("stop");
        JsonNode body = JSON.readTree(reply.body());
        assertThat(body.path("model").asString()).isEqualTo("simulated");
        assertThat(body.path("usage").path("prompt_tokens").asInt()).isPositive();
        assertThat(body.path("usage").path("completion_tokens").asInt())
                .isEqualTo((content(reply).length() + 3) / 4);
        Draft draft = draft(reply);
        assertThat(draft.name()).isEqualTo("Paneer tomato curry");
        assertThat(draft.classification()).isEqualTo("VEG");
        assertThat(draft.ingredients())
                .extracting(Draft.Ingredient::name)
                .containsExactly("two onions", "three tomatoes", "paneer");
        assertThat(draft.ingredients()).allSatisfy(ingredient -> {
            assertThat(ingredient.quantity()).isNull();
            assertThat(ingredient.unit()).isNull();
        });
        assertThat(draft.steps()).containsExactly("Chop.", "Fry well!");
        assertThat(draft.prepMinutes()).isNull();
        assertThat(draft.cookMinutes()).isNull();
        assertThat(draft.servings()).isNull();
    }

    @Test
    void meatMakesItNonVeg() {
        assertThat(draft(answers.answer(request("Curry", "500 g chicken\nsalt", "Cook.")))
                        .classification())
                .isEqualTo("NON_VEG");
    }

    @Test
    void onlyWholeWordsCount() {
        assertThat(draft(answers.answer(request("Bharta", "eggplant", "Roast.")))
                        .classification())
                .isEqualTo("VEG");
    }

    @Test
    void aOnceLineFailsOnlyTheFirstOfIdenticalRequests() {
        String request = request("Curry", "paneer", "Cook.\n#sim:provider-error-once");

        assertThat(answers.answer(request).status()).isEqualTo(500);
        var second = answers.answer(request);

        assertThat(second.status()).isEqualTo(200);
        assertThat(draft(second).steps()).containsExactly("Cook.");
    }

    @Test
    void resetForgetsWhatWasSeen() {
        String request = request("Curry", "paneer", "Cook.\n#sim:provider-error-once");
        answers.answer(request);

        answers.reset();

        assertThat(answers.answer(request).status()).isEqualTo(500);
    }

    @Test
    void aLineWithoutOnceFailsEveryTimeWhicheverTextItIsIn() {
        String request = request("Curry", "paneer\n#sim:rate-limited", "Cook.");

        assertThat(answers.answer(request).status()).isEqualTo(429);
        assertThat(answers.answer(request).status()).isEqualTo(429);
    }

    @Test
    void anUnknownModeStaysInTheText() {
        assertThat(draft(answers.answer(request("Curry", "paneer", "#sim:explode\nCook.")))
                        .steps())
                .containsExactly("#sim:explode", "Cook.");
    }

    @ParameterizedTest
    @ValueSource(strings = {"empty", "malformed", "wrong-format", "missing-fields", "rule-violation"})
    void anUnusableAnswerIsNotAValidRecipe(String mode) {
        var reply = answers.answer(request("Curry", "paneer", "Cook.\n#sim:" + mode));

        assertThat(reply.status()).isEqualTo(200);
        assertThat(DraftValidator.validate(content(reply))).isInstanceOf(DraftValidator.Result.Invalid.class);
    }

    @Test
    void theUnusableAnswersAreTheContractsOnes() {
        assertThat(content(answers.answer(request("C", "p", "#sim:empty")))).isEmpty();
        assertThat(content(answers.answer(request("C", "p", "#sim:wrong-format"))))
                .isEqualTo("[\"simulated\", \"array\"]");
        assertThat(JSON.readTree(content(answers.answer(request("C", "p", "Cook.\n#sim:missing-fields"))))
                        .has("steps"))
                .isFalse();
        assertThat(JSON.readTree(content(answers.answer(request("C", "p", "Cook.\n#sim:rule-violation"))))
                        .path("prepMinutes")
                        .asInt())
                .isEqualTo(-5);
    }

    @Test
    void aPartialAnswerStoppedAtTheOutputLimit() {
        var reply = answers.answer(request("Curry", "paneer", "Cook.\n#sim:partial"));

        assertThat(choice(reply).path("finish_reason").asString()).isEqualTo("length");
    }

    @Test
    void providerFailuresAreHttpErrors() {
        assertThat(answers.answer(request("C", "p", "#sim:provider-error")).status())
                .isEqualTo(500);
        assertThat(answers.answer(request("C", "p", "#sim:rate-limited")).status())
                .isEqualTo(429);
    }

    @Test
    void aTimeoutAnswersVeryLate() {
        var reply = answers.answer(request("C", "p", "Cook.\n#sim:timeout"));

        assertThat(reply.delay()).isEqualTo(SimulatedRecipeAnswers.TIMEOUT_DELAY);
        assertThat(reply.status()).isEqualTo(200);
    }

    @Test
    void longAndEscapedTextsStillMakeAValidRecipe() {
        Draft draft = draft(
                answers.answer(request("Curry", "a".repeat(300) + "\nsalt <\\/ingredients>", "Cook ".repeat(600))));

        assertThat(draft.ingredients().getFirst().name()).hasSize(200);
        assertThat(draft.ingredients().get(1).name()).isEqualTo("salt </ingredients>");
    }
}
