package com.nikhilamin.cooknote.recipe;

import com.nikhilamin.cooknote.recipe.dto.PublicRecipeResponse;
import com.nikhilamin.cooknote.recipe.dto.PublicRecipeSummary;
import com.nikhilamin.cooknote.recipe.dto.RecipeResponse;
import com.nikhilamin.cooknote.recipe.dto.RecipeSummary;
import com.nikhilamin.cooknote.shared.web.KeysetCursor;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Recipe SQL that does not go through the entity: the My Recipes list (004 research R2, R3), the
 * visibility change and the public reads (005 research R3, R6). Every value is a bound parameter;
 * the only SQL that varies comes from this class and {@link RecipeSort}. Every public read filters
 * on {@code visibility = 'PUBLIC'} in the statement itself.
 */
@Repository
public class RecipeQueryRepository {

    private final JdbcClient jdbc;

    public RecipeQueryRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Writes only the visibility and published time, never the version or updated time. */
    void setVisibility(UUID id, UUID ownerId, RecipeVisibility visibility, @Nullable Instant publishedAt) {
        jdbc.sql("""
                        UPDATE recipe SET visibility = :visibility, published_at = :publishedAt
                         WHERE id = :id AND owner_id = :owner
                        """)
                .param("visibility", visibility.name())
                .param(
                        "publishedAt",
                        publishedAt == null ? null : publishedAt.atOffset(ZoneOffset.UTC),
                        Types.TIMESTAMP_WITH_TIMEZONE)
                .param("id", id)
                .param("owner", ownerId)
                .update();
    }

    /**
     * A recipe that is public now, with its creator's current username. The username is the only
     * account column read (005 research R6). Call inside one snapshot, so the lists match the row.
     */
    Optional<PublicRecipeResponse> publicRecipe(UUID id) {
        return jdbc.sql("""
                        SELECT r.name, r.classification, r.prep_minutes, r.cook_minutes, r.servings, r.published_at,
                               u.username
                          FROM recipe r
                          JOIN user_account u ON u.id = r.owner_id
                         WHERE r.id = :id AND r.visibility = 'PUBLIC'
                        """)
                .param("id", id)
                .query((rs, n) -> {
                    Integer prep = rs.getObject("prep_minutes", Integer.class);
                    Integer cook = rs.getObject("cook_minutes", Integer.class);
                    return new PublicRecipeResponse(
                            id,
                            rs.getString("name"),
                            rs.getString("classification"),
                            ingredients(id),
                            steps(id),
                            prep,
                            cook,
                            Recipe.totalMinutes(prep, cook),
                            rs.getString("servings"),
                            rs.getString("username"),
                            rs.getObject("published_at", OffsetDateTime.class).toInstant());
                })
                .optional();
    }

    private List<RecipeResponse.Ingredient> ingredients(UUID recipeId) {
        return jdbc.sql("SELECT name, quantity, unit FROM recipe_ingredient WHERE recipe_id = :id ORDER BY position")
                .param("id", recipeId)
                .query((rs, n) -> new RecipeResponse.Ingredient(
                        rs.getString("name"), rs.getString("quantity"), rs.getString("unit")))
                .list();
    }

    private List<String> steps(UUID recipeId) {
        return jdbc.sql("SELECT text FROM recipe_step WHERE recipe_id = :id ORDER BY position")
                .param("id", recipeId)
                .query(String.class)
                .list();
    }

    /** An Explore card with the published time that places it, for the next cursor. */
    record ExploreRow(PublicRecipeSummary card, Instant publishedAt) {}

    /**
     * Public recipes of all users, newest published first, starting after the cursor: one page plus
     * one row (005 research R6, R7).
     */
    List<ExploreRow> explorePage(ExploreQuery query) {
        StringBuilder sql = new StringBuilder("""
                SELECT r.id, r.name, r.classification, r.prep_minutes, r.cook_minutes, r.published_at,
                       u.username
                  FROM recipe r
                  JOIN user_account u ON u.id = r.owner_id
                 WHERE r.visibility = 'PUBLIC'
                """);
        String pattern = query.likePattern();
        KeysetCursor after = query.cursor();
        if (query.classification() != null) {
            sql.append(" AND r.classification = :classification");
        }
        if (pattern != null) {
            // LIKE, unlike My Recipes' strpos, can use the trigram index across all users.
            sql.append(" AND lower(r.name) LIKE lower(:pattern) ESCAPE '\\'");
        }
        if (after != null) {
            sql.append(" AND (r.published_at, r.id) < (:afterTime, :afterId)");
        }
        sql.append(" ORDER BY r.published_at DESC, r.id DESC LIMIT :limit");

        var statement = jdbc.sql(sql.toString()).param("limit", query.size() + 1);
        if (query.classification() != null) {
            statement = statement.param("classification", query.classification());
        }
        if (pattern != null) {
            statement = statement.param("pattern", pattern);
        }
        if (after != null) {
            statement = statement
                    .param("afterTime", after.time().atOffset(ZoneOffset.UTC))
                    .param("afterId", after.id());
        }
        return statement
                .query((rs, n) -> new ExploreRow(
                        new PublicRecipeSummary(
                                rs.getObject("id", UUID.class),
                                rs.getString("name"),
                                rs.getString("classification"),
                                Recipe.totalMinutes(
                                        rs.getObject("prep_minutes", Integer.class),
                                        rs.getObject("cook_minutes", Integer.class)),
                                rs.getString("username")),
                        rs.getObject("published_at", OffsetDateTime.class).toInstant()))
                .list();
    }

    /** One page plus one row, so the caller can tell whether more exist. */
    public List<RecipeSummary> page(RecipeListQuery query) {
        StringBuilder sql = new StringBuilder("""
                SELECT id, name, classification, prep_minutes, cook_minutes, updated_at, visibility
                  FROM recipe
                 WHERE owner_id = :owner
                """);
        if (query.classification() != null) {
            sql.append(" AND classification = :classification");
        }
        if (query.q() != null) {
            // A plain substring test, so %, _ and \ match themselves.
            sql.append(" AND strpos(lower(name), lower(:q)) > 0");
        }
        sql.append(" ORDER BY ").append(query.sort().orderBy()).append(" LIMIT :limit OFFSET :offset");

        var statement = jdbc.sql(sql.toString())
                .param("owner", query.ownerId())
                .param("limit", query.size() + 1)
                .param("offset", (long) query.page() * query.size());
        if (query.classification() != null) {
            statement = statement.param("classification", query.classification());
        }
        if (query.q() != null) {
            statement = statement.param("q", query.q());
        }
        return statement
                .query((rs, n) -> new RecipeSummary(
                        rs.getObject("id", UUID.class),
                        rs.getString("name"),
                        rs.getString("classification"),
                        Recipe.totalMinutes(
                                rs.getObject("prep_minutes", Integer.class),
                                rs.getObject("cook_minutes", Integer.class)),
                        rs.getObject("updated_at", OffsetDateTime.class).toInstant(),
                        RecipeVisibility.valueOf(rs.getString("visibility"))))
                .list();
    }
}
