package com.nikhilamin.cooknote.recipe;

import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.anonymous;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.seedRecipes;
import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.shared.web.KeysetCursor;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * SC-003: Explore answers in under a second with 10,000 public recipes from 100 users and 10,000
 * private ones, and uses its indexes (research R8).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestcontainer.class)
class ExplorePerformanceIT {

    private static final int RUNS = 20;
    private static final int PAGE = 20;
    private static final int USERS = 100;
    private static final Instant BASE = Instant.parse("2025-01-01T00:00:00Z");

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    private final List<UUID> owners = new ArrayList<>();

    @BeforeEach
    void seed() {
        for (int n = 0; n < USERS; n++) {
            UUID owner = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO user_account (id, username, password_hash, role, created_at)
                    VALUES (?, ?, '{argon2}not-a-real-hash', 'USER', now())
                    """, owner, ApiClient.uniqueUsername("Perf"));
            owners.add(owner);
            String classification = n % 3 == 0 ? "NON_VEG" : "VEG";
            // "Butter" is common (one user in five); "Saffron" is in only a handful of names.
            String name = n % 5 == 0 ? "Butter dish {n}" : "Dal number {n}";
            Instant from = BASE.plusSeconds(n * 1_000L);
            seedRecipes(jdbc, owner, n == 7 ? 95 : 100, "PUBLIC", from, classification, name);
            seedRecipes(jdbc, owner, 100, "PRIVATE", from, classification, "Family secret {n}");
        }
        seedRecipes(jdbc, owners.get(7), 5, "PUBLIC", BASE.plusSeconds(50_000), "VEG", "Saffron zarda {n}");
        // VACUUM too, as autovacuum would: it merges the trigram index's pending entries.
        jdbc.execute("VACUUM ANALYZE recipe");
        jdbc.execute("VACUUM ANALYZE user_account");
    }

    @AfterEach
    void removeTheData() {
        owners.forEach(owner -> jdbc.update("DELETE FROM user_account WHERE id = ?", owner));
        owners.clear();
    }

    /** A cursor pointing just after the {@code offset}th public recipe matching the condition. */
    private String cursorAfter(String condition, int offset) {
        return jdbc.queryForObject(
                "SELECT published_at, id FROM recipe WHERE visibility = 'PUBLIC'" + condition
                        + " ORDER BY published_at DESC, id DESC OFFSET ? LIMIT 1",
                (rs, n) -> new KeysetCursor(
                                rs.getObject("published_at", Timestamp.class).toInstant(),
                                rs.getObject("id", UUID.class))
                        .encode(),
                offset);
    }

    private record Case(String query, String condition) {}

    @Test
    void firstMiddleAndLastPagesAnswerWithinOneSecond() {
        List<Case> cases = List.of(
                new Case("", ""),
                new Case("classification=VEG", " AND classification = 'VEG'"),
                new Case("classification=NON_VEG", " AND classification = 'NON_VEG'"),
                new Case("q=butter", " AND lower(name) LIKE '%butter%'"),
                new Case("q=saffron", " AND lower(name) LIKE '%saffron%'"));
        try (ApiClient visitor = anonymous(port)) {
            for (Case test : cases) {
                int matches = jdbc.queryForObject(
                        "SELECT count(*) FROM recipe WHERE visibility = 'PUBLIC'" + test.condition(), Integer.class);
                assertThat(matches).as(test.query()).isPositive();
                List<String> pages = new ArrayList<>(List.of(test.query()));
                if (matches > PAGE) {
                    for (int offset : new int[] {matches / 2, matches - PAGE - 1}) {
                        pages.add(test.query() + "&cursor=" + cursorAfter(test.condition(), offset));
                    }
                }
                for (String query : pages) {
                    String path = "/api/v1/public/recipes?" + query;
                    List<Long> millis = new ArrayList<>();
                    for (int run = 0; run < RUNS; run++) {
                        long start = System.nanoTime();
                        Response response = visitor.get(path);
                        millis.add((System.nanoTime() - start) / 1_000_000);
                        assertThat(response.status()).as(response.body()).isEqualTo(200);
                        assertThat(response.json().path("items").size()).isPositive();
                    }
                    Collections.sort(millis);

                    long p95 = millis.get((int) Math.ceil(RUNS * 0.95) - 1);
                    assertThat(p95).as("95th percentile ms of %s", path).isLessThan(1000);
                }
            }
        }
    }

    private String plan(String condition) {
        return String.join(
                "\n",
                jdbc.queryForList("""
                        EXPLAIN SELECT r.id, r.name, r.classification, r.prep_minutes, r.cook_minutes,
                                       r.published_at, u.username
                                  FROM recipe r
                                  JOIN user_account u ON u.id = r.owner_id
                                 WHERE r.visibility = 'PUBLIC'
                        """ + condition + " ORDER BY r.published_at DESC, r.id DESC LIMIT 21", String.class));
    }

    @Test
    void theQueriesUseThePartialIndexes() {
        assertThat(plan("")).contains("recipe_public_published_idx");
        assertThat(plan(" AND lower(r.name) LIKE lower('%saffron%') ESCAPE '\\'"))
                .contains("recipe_public_name_trgm_idx");
    }
}
