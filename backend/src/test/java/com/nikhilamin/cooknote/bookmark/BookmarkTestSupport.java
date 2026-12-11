package com.nikhilamin.cooknote.bookmark;

import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.recipe.RecipeTestSupport;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** Helpers for bookmark integration tests. Users and recipes come from {@link RecipeTestSupport}. */
public final class BookmarkTestSupport {

    private BookmarkTestSupport() {}

    public static UUID publicRecipe(JdbcTemplate jdbc, UUID owner, String name) {
        return RecipeTestSupport.insertPublicRecipe(jdbc, owner, name, "VEG", Instant.now());
    }

    public static String path(Object recipeId) {
        return "/api/v1/bookmarks/" + recipeId;
    }

    public static Response put(ApiClient client, Object recipeId) {
        return client.put(path(recipeId), null);
    }

    /** Saves through the API and expects success. */
    public static void save(ApiClient client, UUID recipeId) {
        Response response = put(client, recipeId);
        assertThat(response.status()).as(response.body()).isEqualTo(200);
    }

    public static int bookmarksOfRecipe(JdbcTemplate jdbc, UUID recipeId) {
        return jdbc.queryForObject("SELECT count(*) FROM bookmark WHERE recipe_id = ?", Integer.class, recipeId);
    }

    public static int bookmarksOfUser(JdbcTemplate jdbc, UUID userId) {
        return jdbc.queryForObject("SELECT count(*) FROM bookmark WHERE user_id = ?", Integer.class, userId);
    }

    /** A row written past the save rules, to test the guards in the queries. */
    public static void insertBookmark(JdbcTemplate jdbc, UUID userId, UUID recipeId, Instant savedAt) {
        jdbc.update(
                "INSERT INTO bookmark (user_id, recipe_id, created_at) VALUES (?, ?, ?)",
                userId,
                recipeId,
                Timestamp.from(savedAt));
    }

    public static List<UUID> ids(JsonNode page) {
        List<UUID> ids = new ArrayList<>();
        page.path("items")
                .forEach(item -> ids.add(UUID.fromString(item.path("id").asString())));
        return ids;
    }

    /** The first page of the caller's Saved list. */
    public static List<UUID> savedIds(ApiClient client) {
        Response response = client.get("/api/v1/bookmarks?size=50");
        assertThat(response.status()).as(response.body()).isEqualTo(200);
        return ids(response.json());
    }
}
