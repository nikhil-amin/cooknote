package com.nikhilamin.cooknote.profile;

import com.nikhilamin.cooknote.profile.dto.ProfileSummary;
import com.nikhilamin.cooknote.recipe.Recipe;
import com.nikhilamin.cooknote.recipe.RecipeQueryRepository;
import com.nikhilamin.cooknote.recipe.dto.PublicRecipeSummary;
import com.nikhilamin.cooknote.shared.web.KeysetCursor;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The reads behind a public profile. Nothing is stored for a profile, so both statements read the
 * live account and recipe rows (research R5). The username is the only account column returned, and
 * both filter on {@code visibility = 'PUBLIC'} themselves.
 */
@Repository
class ProfileQueryRepository {

    private final JdbcClient jdbc;

    ProfileQueryRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** A user with a profile: the ID stays inside the service. */
    record ProfileRow(UUID id, ProfileSummary summary) {}

    /** A card with the published time that places it, for the next cursor. */
    record ProfileRecipeRow(PublicRecipeSummary card, Instant publishedAt) {}

    /**
     * The user at this address, in any letter case, with their published-recipe count. Only
     * ordinary users have a profile (research R3, R4).
     */
    Optional<ProfileRow> find(String username) {
        return jdbc.sql("""
                        SELECT u.id, u.username,
                               (SELECT count(*) FROM recipe r
                                 WHERE r.owner_id = u.id AND r.visibility = 'PUBLIC') AS published
                          FROM user_account u
                         WHERE lower(u.username) = lower(:username) AND u.role = 'USER'
                        """)
                .param("username", username)
                .query((rs, n) -> new ProfileRow(
                        rs.getObject("id", UUID.class),
                        new ProfileSummary(rs.getString("username"), rs.getLong("published"))))
                .optional();
    }

    /**
     * The user's public recipes, newest published first, starting after the cursor: one page plus
     * one row (research R6, R7).
     */
    List<ProfileRecipeRow> recipesPage(UUID ownerId, ProfileRecipesQuery query) {
        StringBuilder sql = new StringBuilder("""
                SELECT r.id, r.name, r.classification, r.prep_minutes, r.cook_minutes, r.published_at,
                       u.username, p.id AS photo_id, p.width AS photo_width, p.height AS photo_height
                  FROM recipe r
                  JOIN user_account u ON u.id = r.owner_id
                  LEFT JOIN recipe_photo p ON p.recipe_id = r.id
                 WHERE r.owner_id = :owner AND r.visibility = 'PUBLIC'
                """);
        KeysetCursor after = query.cursor();
        if (after != null) {
            sql.append(" AND (r.published_at, r.id) < (:afterTime, :afterId)");
        }
        sql.append(" ORDER BY r.published_at DESC, r.id DESC LIMIT :limit");

        var statement = jdbc.sql(sql.toString()).param("owner", ownerId).param("limit", query.size() + 1);
        if (after != null) {
            statement = statement
                    .param("afterTime", after.time().atOffset(ZoneOffset.UTC))
                    .param("afterId", after.id());
        }
        return statement
                .query((rs, n) -> new ProfileRecipeRow(
                        new PublicRecipeSummary(
                                rs.getObject("id", UUID.class),
                                rs.getString("name"),
                                rs.getString("classification"),
                                Recipe.totalMinutes(
                                        rs.getObject("prep_minutes", Integer.class),
                                        rs.getObject("cook_minutes", Integer.class)),
                                rs.getString("username"),
                                RecipeQueryRepository.photo(rs)),
                        rs.getObject("published_at", OffsetDateTime.class).toInstant()))
                .list();
    }
}
