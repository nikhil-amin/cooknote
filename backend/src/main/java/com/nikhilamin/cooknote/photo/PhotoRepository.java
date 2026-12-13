package com.nikhilamin.cooknote.photo;

import java.sql.Types;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** {@code recipe_photo} SQL (data-model.md, research R7, R10, R12). Every value is a bound parameter. */
@Repository
class PhotoRepository {

    private final JdbcClient jdbc;

    PhotoRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** A recipe's current photo. */
    record PhotoRow(UUID id, int width, int height) {}

    /**
     * What decides whether a photo may be served (research R10). {@code recipeId} is the recipe's
     * ID, or the one reserved for an unfinished entry; either way it names the photo's folder.
     */
    record ServingRow(UUID photoId, UUID recipeId, UUID ownerId, boolean recipePublic) {}

    void insert(UUID recipeId, UUID photoId, int width, int height, Instant now) {
        jdbc.sql("""
                        INSERT INTO recipe_photo (recipe_id, id, width, height, created_at)
                        VALUES (:recipe, :id, :width, :height, :now)
                        """)
                .param("recipe", recipeId)
                .param("id", photoId)
                .param("width", width)
                .param("height", height)
                .param(
                        "now",
                        now.truncatedTo(ChronoUnit.MICROS).atOffset(ZoneOffset.UTC),
                        Types.TIMESTAMP_WITH_TIMEZONE)
                .update();
    }

    Optional<PhotoRow> findByRecipe(UUID recipeId) {
        return jdbc.sql("SELECT id, width, height FROM recipe_photo WHERE recipe_id = :recipe")
                .param("recipe", recipeId)
                .query((rs, n) -> new PhotoRow(rs.getObject("id", UUID.class), rs.getInt("width"), rs.getInt("height")))
                .optional();
    }

    /** {@code true} when the recipe had a photo. */
    boolean deleteByRecipe(UUID recipeId) {
        return jdbc.sql("DELETE FROM recipe_photo WHERE recipe_id = :recipe")
                        .param("recipe", recipeId)
                        .update()
                == 1;
    }

    /**
     * The photo's folder, owner and visibility in one statement, read at the time of the request.
     * The photo of an unfinished entry is never public (010 research R5).
     */
    Optional<ServingRow> findForServing(UUID photoId) {
        return jdbc.sql("""
                        SELECT p.id, p.recipe_id, r.owner_id, r.visibility = 'PUBLIC' AS is_public
                          FROM recipe_photo p
                          JOIN recipe r ON r.id = p.recipe_id
                         WHERE p.id = :id
                        UNION ALL
                        SELECT p.id, s.planned_recipe_id, s.owner_id, FALSE
                          FROM submission_photo p
                          JOIN submission s ON s.id = p.submission_id
                         WHERE p.id = :id
                        """)
                .param("id", photoId)
                .query((rs, n) -> new ServingRow(
                        rs.getObject("id", UUID.class),
                        rs.getObject("recipe_id", UUID.class),
                        rs.getObject("owner_id", UUID.class),
                        rs.getBoolean("is_public")))
                .optional();
    }

    /** Whether files at {@code {owner}/{recipe}/{photo}-…} belong to a stored photo (research R12). */
    boolean existsFor(UUID photoId, UUID recipeId, UUID ownerId) {
        return jdbc.sql("""
                        SELECT EXISTS (SELECT 1 FROM recipe_photo p JOIN recipe r ON r.id = p.recipe_id
                                        WHERE p.id = :id AND p.recipe_id = :recipe AND r.owner_id = :owner)
                            OR EXISTS (SELECT 1 FROM submission_photo p JOIN submission s ON s.id = p.submission_id
                                        WHERE p.id = :id AND s.planned_recipe_id = :recipe AND s.owner_id = :owner)
                        """)
                .param("id", photoId)
                .param("recipe", recipeId)
                .param("owner", ownerId)
                .query(Boolean.class)
                .single();
    }
}
