package com.nikhilamin.cooknote.profile;

import static com.nikhilamin.cooknote.profile.ProfileTestSupport.deleteAccount;
import static com.nikhilamin.cooknote.profile.ProfileTestSupport.recipesPath;
import static com.nikhilamin.cooknote.profile.ProfileTestSupport.summaryPath;
import static com.nikhilamin.cooknote.profile.ProfileTestSupport.usernameOf;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.anonymous;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.insertPublicRecipe;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.insertRecipe;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.newUser;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.snapshot;
import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.recipe.RecipeTestSupport.User;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** The open profile endpoints (contracts/profiles-api.md; SC-004, SC-005). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestcontainer.class)
class ProfileApiIT {

    private static final Instant PUBLISHED = Instant.parse("2026-12-01T10:00:00Z");

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    private static void assertNoStore(Response response) {
        assertThat(response.header("Cache-Control"))
                .hasValueSatisfying(v -> assertThat(v).contains("no-store"));
    }

    @Test
    void aVisitorGetsTheUsernameAsStoredAndTheCountOnly() {
        try (User owner = newUser(port, jdbc, "MixedCase");
                ApiClient visitor = anonymous(port)) {
            insertPublicRecipe(jdbc, owner.id(), "Dal", "VEG", PUBLISHED);
            String username = usernameOf(jdbc, owner.id());

            for (String path : List.of(
                    summaryPath(username),
                    summaryPath(username.toUpperCase(Locale.ROOT)),
                    summaryPath(username.toLowerCase(Locale.ROOT)))) {
                Response response = visitor.get(path);

                assertThat(response.status()).as(response.body()).isEqualTo(200);
                assertNoStore(response);
                assertThat(response.setCookies())
                        .noneSatisfy(cookie -> assertThat(cookie).startsWith(ApiClient.SESSION_COOKIE + "="));
                assertThat(response.json().propertyNames())
                        .containsExactlyInAnyOrder("username", "publishedRecipeCount");
                assertThat(response.json().path("username").asString()).isEqualTo(username);
                assertThat(response.json().path("publishedRecipeCount").asInt()).isEqualTo(1);
            }
        }
    }

    @Test
    void responsesHoldNoInternalIdAndNothingPrivate() {
        try (User owner = newUser(port, jdbc, "Secretive");
                ApiClient visitor = anonymous(port)) {
            UUID shown = insertPublicRecipe(jdbc, owner.id(), "Shown dish", "NON_VEG", PUBLISHED);
            UUID hidden = insertRecipe(jdbc, owner.id(), "Family secret");
            String username = usernameOf(jdbc, owner.id());

            for (ApiClient caller : List.of(visitor, owner.client())) {
                Response summary = caller.get(summaryPath(username));
                Response list = caller.get(recipesPath(username));

                assertNoStore(list);
                assertThat(summary.json().path("publishedRecipeCount").asInt()).isEqualTo(1);
                assertThat(list.json().propertyNames()).containsExactlyInAnyOrder("items", "nextCursor");
                assertThat(list.json().path("items").size()).isEqualTo(1);
                JsonNode item = list.json().path("items").get(0);
                assertThat(item.propertyNames())
                        .containsExactlyInAnyOrder(
                                "id", "name", "classification", "totalMinutes", "creatorUsername", "photo");
                assertThat(item.path("id").asString()).isEqualTo(shown.toString());
                assertThat(item.path("name").asString()).isEqualTo("Shown dish");
                assertThat(item.path("classification").asString()).isEqualTo("NON_VEG");
                assertThat(item.path("totalMinutes").asInt()).isEqualTo(30);
                assertThat(item.path("creatorUsername").asString()).isEqualTo(username);
                assertThat(summary.body() + list.body())
                        .doesNotContain(owner.id().toString(), hidden.toString(), "Family secret");
            }
        }
    }

    /** Everything in a not-found body except {@code instance}, which echoes the request path. */
    private static Map<String, String> withoutInstance(Response response) {
        assertThat(response.json().propertyNames()).contains("instance");
        Map<String, String> members = new LinkedHashMap<>();
        response.json().propertyNames().stream()
                .sorted()
                .filter(name -> !name.equals("instance"))
                .forEach(name -> members.put(name, response.json().path(name).asString()));
        return members;
    }

    @Test
    void everyReasonForNotFoundLooksTheSame() {
        try (User leaver = newUser(port, jdbc, "Leaving");
                ApiClient visitor = anonymous(port)) {
            String deleted = usernameOf(jdbc, leaver.id());
            insertPublicRecipe(jdbc, leaver.id(), "Gone", "VEG", PUBLISHED);
            deleteAccount(leaver);

            List<Map<String, String>> bodies = new ArrayList<>();
            for (String username :
                    List.of(ApiClient.uniqueUsername("Never"), "ab", "a".repeat(31), "a-b", "a.b", "admin", deleted)) {
                for (String path : List.of(
                        summaryPath(username), recipesPath(username), recipesPath(username) + "?cursor=bad&size=0")) {
                    Response response = visitor.get(path);

                    assertThat(response.status()).as(path).isEqualTo(404);
                    assertThat(response.code()).as(path).isEqualTo("PROFILE_NOT_FOUND");
                    assertThat(response.json().path("detail").asString()).isEqualTo("This profile could not be found.");
                    bodies.add(withoutInstance(response));
                }
            }

            assertThat(bodies).containsOnly(bodies.getFirst());
        }
    }

    @Test
    void anEncodedNullCharacterIsRefused() {
        try (ApiClient visitor = anonymous(port)) {
            for (String path : List.of(summaryPath("abc%00"), recipesPath("abc%00"))) {
                Response response = visitor.get(path);

                assertThat(response.status()).as(path).isBetween(400, 499);
                assertThat(response.body()).doesNotContain("publishedRecipeCount", "\"items\"");
            }
        }
    }

    @Test
    void badPagingIsRefusedForAnExistingProfile() {
        try (User owner = newUser(port, jdbc, "Paged");
                ApiClient visitor = anonymous(port)) {
            String username = usernameOf(jdbc, owner.id());

            for (String query : List.of("?size=0", "?size=51", "?cursor=nonsense")) {
                Response response = visitor.get(recipesPath(username) + query);

                assertThat(response.status()).as(query).isEqualTo(400);
                assertThat(response.code()).isEqualTo("VALIDATION_FAILED");
                assertThat(response.json().path("errors").get(0).path("field").asString())
                        .isEqualTo(query.startsWith("?size") ? "size" : "cursor");
            }
        }
    }

    @Test
    void profilesAreReadOnly() {
        try (User owner = newUser(port, jdbc, "Fixed");
                ApiClient visitor = anonymous(port)) {
            UUID recipe = insertPublicRecipe(jdbc, owner.id(), "Dal", "VEG", PUBLISHED);
            String username = usernameOf(jdbc, owner.id());
            String account = "SELECT * FROM user_account WHERE id = ?";
            String recipeBefore = snapshot(jdbc, recipe);
            String accountBefore = jdbc.queryForList(account, owner.id()).toString();

            for (String method : List.of("POST", "PUT", "DELETE")) {
                for (String path : List.of(summaryPath(username), recipesPath(username))) {
                    assertThat(visitor.sendWithoutCsrf(method, path, null).status())
                            .as("%s %s", method, path)
                            .isEqualTo(403);
                }
            }

            assertThat(snapshot(jdbc, recipe)).isEqualTo(recipeBefore);
            assertThat(jdbc.queryForList(account, owner.id()).toString()).isEqualTo(accountBefore);
        }
    }
}
