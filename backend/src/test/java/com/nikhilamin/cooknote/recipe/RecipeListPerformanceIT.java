package com.nikhilamin.cooknote.recipe;

import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.newUser;
import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.recipe.RecipeTestSupport.User;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** SC-002: My Recipes answers in under a second with 1,000 recipes for one user. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestcontainer.class)
class RecipeListPerformanceIT {

    private static final int RUNS = 20;

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    private void seed(UUID owner, int count) {
        jdbc.update("""
                WITH ids AS (
                    SELECT gen_random_uuid() AS submission_id, n FROM generate_series(1, ?) AS n
                ), submissions AS (
                    INSERT INTO submission (id, owner_id, method_text, planned_recipe_id, status, created_at,
                                            status_changed_at, next_attempt_trigger)
                    SELECT submission_id, ?, 'Chop onions.', gen_random_uuid(), 'SAVED', now(), now(), 'SUBMISSION'
                      FROM ids
                )
                INSERT INTO recipe (id, owner_id, source_submission_id, name, classification, prep_minutes,
                                    cook_minutes, created_at, updated_at)
                SELECT gen_random_uuid(), ?, submission_id,
                       CASE WHEN n % 10 = 0 THEN 'Butter dish ' ELSE 'Dal number ' END || n,
                       CASE WHEN n % 3 = 0 THEN 'NON_VEG' ELSE 'VEG' END, 10, 20,
                       now() - make_interval(mins => n), now() - make_interval(mins => n % 97)
                  FROM ids
                """, count, owner, owner);
    }

    @Test
    void everySortAndFilterAnswersWithinOneSecond() {
        try (User user = newUser(port, jdbc, "Bulk");
                User other = newUser(port, jdbc, "Neighbour")) {
            seed(user.id(), 1000);
            seed(other.id(), 500);
            jdbc.execute("ANALYZE recipe");

            for (String sort : List.of("updated", "newest", "oldest", "name")) {
                for (String filter :
                        List.of("", "&q=butter", "&classification=NON_VEG", "&q=butter&classification=VEG")) {
                    // The first page and a late one (the last page of the unfiltered list).
                    for (int page : new int[] {0, filter.isEmpty() ? 49 : 1}) {
                        String path = "/api/v1/recipes?sort=" + sort + filter + "&page=" + page;
                        List<Long> millis = new ArrayList<>();
                        for (int run = 0; run < RUNS; run++) {
                            long start = System.nanoTime();
                            Response response = user.client().get(path);
                            millis.add((System.nanoTime() - start) / 1_000_000);
                            assertThat(response.status()).isEqualTo(200);
                            assertThat(response.json().path("items").size()).isPositive();
                        }
                        Collections.sort(millis);

                        long p95 = millis.get((int) Math.ceil(RUNS * 0.95) - 1);
                        assertThat(p95).as("95th percentile ms of %s", path).isLessThan(1000);
                    }
                }
            }
        }
    }
}
