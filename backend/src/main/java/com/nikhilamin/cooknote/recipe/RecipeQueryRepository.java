package com.nikhilamin.cooknote.recipe;

import com.nikhilamin.cooknote.recipe.dto.RecipeSummary;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The My Recipes list (research R2, R3): only the card columns, never ingredients or steps. Every
 * value is a bound parameter; the only SQL that varies comes from this class and {@link
 * RecipeSort}.
 */
@Repository
public class RecipeQueryRepository {

    private final JdbcClient jdbc;

    public RecipeQueryRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** One page plus one row, so the caller can tell whether more exist. */
    public List<RecipeSummary> page(RecipeListQuery query) {
        StringBuilder sql = new StringBuilder("""
                SELECT id, name, classification, prep_minutes, cook_minutes, updated_at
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
                        rs.getObject("updated_at", OffsetDateTime.class).toInstant()))
                .list();
    }
}
