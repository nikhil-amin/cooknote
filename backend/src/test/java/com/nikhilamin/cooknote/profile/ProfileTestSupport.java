package com.nikhilamin.cooknote.profile;

import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.recipe.RecipeTestSupport;
import com.nikhilamin.cooknote.recipe.RecipeTestSupport.User;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** Helpers for profile integration tests, on top of {@link RecipeTestSupport}. */
final class ProfileTestSupport {

    private ProfileTestSupport() {}

    static String summaryPath(String username) {
        return "/api/v1/public/profiles/" + username;
    }

    static String recipesPath(String username) {
        return summaryPath(username) + "/recipes";
    }

    static String usernameOf(JdbcTemplate jdbc, UUID userId) {
        return jdbc.queryForObject("SELECT username FROM user_account WHERE id = ?", String.class, userId);
    }

    /** Renames the signed-in account and returns the new name. */
    static String rename(User user, String prefix) {
        String name = ApiClient.uniqueUsername(prefix);
        assertThat(user.client()
                        .put("/api/v1/account/username", Map.of("username", name))
                        .status())
                .isEqualTo(200);
        return name;
    }

    static void deleteAccount(User user) {
        assertThat(user.client()
                        .post("/api/v1/account/deletion", Map.of("password", RecipeTestSupport.PASSWORD))
                        .status())
                .isEqualTo(204);
    }

    static List<UUID> ids(JsonNode page) {
        List<UUID> ids = new ArrayList<>();
        page.path("items")
                .forEach(item -> ids.add(UUID.fromString(item.path("id").asString())));
        return ids;
    }

    static long count(ApiClient client, String username) {
        Response response = client.get(summaryPath(username));
        assertThat(response.status()).as(response.body()).isEqualTo(200);
        return response.json().path("publishedRecipeCount").asLong();
    }

    /** Every listed ID over all pages, following {@code nextCursor} until it is null. */
    static List<UUID> allIds(ApiClient client, String username, int size) {
        List<UUID> all = new ArrayList<>();
        String cursor = null;
        for (int page = 0; page < 100; page++) {
            Response response =
                    client.get(recipesPath(username) + "?size=" + size + (cursor == null ? "" : "&cursor=" + cursor));
            assertThat(response.status()).as(response.body()).isEqualTo(200);
            all.addAll(ids(response.json()));
            JsonNode next = response.json().path("nextCursor");
            if (next.isNull()) {
                return all;
            }
            assertThat(ids(response.json())).hasSize(size);
            cursor = next.asString();
        }
        throw new AssertionError("nextCursor never became null");
    }
}
