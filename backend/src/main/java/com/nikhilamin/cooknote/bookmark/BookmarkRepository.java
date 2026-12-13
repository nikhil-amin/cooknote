package com.nikhilamin.cooknote.bookmark;

import com.nikhilamin.cooknote.recipe.Recipe;
import com.nikhilamin.cooknote.recipe.RecipeQueryRepository;
import com.nikhilamin.cooknote.recipe.RecipeVisibility;
import com.nikhilamin.cooknote.recipe.dto.PublicRecipeSummary;
import com.nikhilamin.cooknote.shared.web.KeysetCursor;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Bookmark SQL (006 research R3, R6). Every value is a bound parameter. */
@Repository
class BookmarkRepository {

    private final JdbcClient jdbc;

    BookmarkRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** What decides whether a recipe may be saved. */
    record LockedRecipe(UUID ownerId, RecipeVisibility visibility) {}

    /**
     * The recipe, share-locked until the transaction ends. This conflicts with the lock taken to
     * make it private or delete it, so a save cannot slip in beside either (research R3).
     */
    Optional<LockedRecipe> lockRecipe(UUID recipeId) {
        return jdbc.sql("SELECT owner_id, visibility FROM recipe WHERE id = :id FOR SHARE")
                .param("id", recipeId)
                .query((rs, n) -> new LockedRecipe(
                        rs.getObject("owner_id", UUID.class), RecipeVisibility.valueOf(rs.getString("visibility"))))
                .optional();
    }

    /** {@code false} when the user had already saved the recipe; its saved time stays. */
    boolean insertIfAbsent(UUID userId, UUID recipeId, Instant now) {
        return jdbc.sql("""
                        INSERT INTO bookmark (user_id, recipe_id, created_at) VALUES (:user, :recipe, :now)
                        ON CONFLICT (user_id, recipe_id) DO NOTHING
                        """)
                        .param("user", userId)
                        .param("recipe", recipeId)
                        // The database keeps microseconds; a response must match a later read.
                        .param(
                                "now",
                                now.truncatedTo(ChronoUnit.MICROS).atOffset(ZoneOffset.UTC),
                                Types.TIMESTAMP_WITH_TIMEZONE)
                        .update()
                == 1;
    }

    Optional<Instant> savedAt(UUID userId, UUID recipeId) {
        return jdbc.sql("SELECT created_at FROM bookmark WHERE user_id = :user AND recipe_id = :recipe")
                .param("user", userId)
                .param("recipe", recipeId)
                .query((rs, n) ->
                        rs.getObject("created_at", OffsetDateTime.class).toInstant())
                .optional();
    }

    /** Removes the user's own bookmark only; {@code false} when there was none. */
    boolean delete(UUID userId, UUID recipeId) {
        return jdbc.sql("DELETE FROM bookmark WHERE user_id = :user AND recipe_id = :recipe")
                        .param("user", userId)
                        .param("recipe", recipeId)
                        .update()
                == 1;
    }

    /** Removes every user's bookmark to the recipe and returns how many there were. */
    int deleteForRecipe(UUID recipeId) {
        return jdbc.sql("DELETE FROM bookmark WHERE recipe_id = :recipe")
                .param("recipe", recipeId)
                .update();
    }

    /** A Saved card with the saved time that places it, for the next cursor. */
    record SavedRow(PublicRecipeSummary card, Instant savedAt) {}

    /**
     * The user's saved recipes that are public now, newest saved first, starting after the cursor
     * (research R6). The recipe and username are read live, never copied.
     */
    List<SavedRow> page(UUID userId, @Nullable KeysetCursor after, int limit) {
        StringBuilder sql = new StringBuilder("""
                SELECT r.id, r.name, r.classification, r.prep_minutes, r.cook_minutes, u.username, b.created_at,
                       p.id AS photo_id, p.width AS photo_width, p.height AS photo_height
                  FROM bookmark b
                  JOIN recipe r ON r.id = b.recipe_id AND r.visibility = 'PUBLIC'
                  JOIN user_account u ON u.id = r.owner_id
                  LEFT JOIN recipe_photo p ON p.recipe_id = r.id
                 WHERE b.user_id = :user
                """);
        if (after != null) {
            sql.append(" AND (b.created_at, b.recipe_id) < (:afterTime, :afterId)");
        }
        sql.append(" ORDER BY b.created_at DESC, b.recipe_id DESC LIMIT :limit");

        var statement = jdbc.sql(sql.toString()).param("user", userId).param("limit", limit);
        if (after != null) {
            statement = statement
                    .param("afterTime", after.time().atOffset(ZoneOffset.UTC), Types.TIMESTAMP_WITH_TIMEZONE)
                    .param("afterId", after.id());
        }
        return statement
                .query((rs, n) -> new SavedRow(
                        new PublicRecipeSummary(
                                rs.getObject("id", UUID.class),
                                rs.getString("name"),
                                rs.getString("classification"),
                                Recipe.totalMinutes(
                                        rs.getObject("prep_minutes", Integer.class),
                                        rs.getObject("cook_minutes", Integer.class)),
                                rs.getString("username"),
                                RecipeQueryRepository.photo(rs)),
                        rs.getObject("created_at", OffsetDateTime.class).toInstant()))
                .list();
    }
}
