package com.nikhilamin.cooknote.bookmark;

import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.newUser;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.seedRecipes;
import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.recipe.RecipeTestSupport.User;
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
 * SC-002: a Saved page answers in under a second with 100,000 bookmarks, 1,000 of them for one
 * user, and uses its index (research R6).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestcontainer.class)
class BookmarkPerformanceIT {

    private static final int RUNS = 20;
    private static final int PAGE = 20;
    private static final int RECIPES = 1_000;
    private static final int OTHER_SAVERS = 99;

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    private User saver;
    private final List<UUID> accounts = new ArrayList<>();

    private UUID account() {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO user_account (id, username, password_hash, role, created_at)
                VALUES (?, ?, '{argon2}not-a-real-hash', 'USER', now())
                """, id, ApiClient.uniqueUsername("Perf"));
        accounts.add(id);
        return id;
    }

    /** One bookmark by the user on every recipe of the owner, a second apart. */
    private void saveAll(UUID user, UUID owner) {
        jdbc.update("""
                INSERT INTO bookmark (user_id, recipe_id, created_at)
                SELECT ?, id, timestamptz '2026-01-01' + make_interval(secs => row_number() OVER (ORDER BY id))
                  FROM recipe WHERE owner_id = ?
                """, user, owner);
    }

    @BeforeEach
    void seed() {
        UUID owner = account();
        seedRecipes(jdbc, owner, RECIPES, "PUBLIC", Instant.parse("2025-01-01T00:00:00Z"), "VEG", "Dal number {n}");
        saver = newUser(port, jdbc, "PerfSaver");
        accounts.add(saver.id());
        saveAll(saver.id(), owner);
        for (int n = 0; n < OTHER_SAVERS; n++) {
            saveAll(account(), owner);
        }
        jdbc.execute("VACUUM ANALYZE bookmark");
        jdbc.execute("VACUUM ANALYZE recipe");
        jdbc.execute("VACUUM ANALYZE user_account");
    }

    @AfterEach
    void removeTheData() {
        saver.close();
        accounts.forEach(id -> jdbc.update("DELETE FROM user_account WHERE id = ?", id));
        accounts.clear();
    }

    /** A cursor pointing just after the saver's bookmark at {@code offset}. */
    private String cursorAfter(int offset) {
        return jdbc.queryForObject(
                "SELECT created_at, recipe_id FROM bookmark WHERE user_id = ?"
                        + " ORDER BY created_at DESC, recipe_id DESC OFFSET ? LIMIT 1",
                (rs, n) -> new KeysetCursor(
                                rs.getObject("created_at", Timestamp.class).toInstant(),
                                rs.getObject("recipe_id", UUID.class))
                        .encode(),
                saver.id(),
                offset);
    }

    @Test
    void firstMiddleAndLastPagesAnswerWithinOneSecond() {
        assertThat(jdbc.queryForObject("SELECT count(*) FROM bookmark", Integer.class))
                .isGreaterThanOrEqualTo(RECIPES * (OTHER_SAVERS + 1));
        for (String query :
                List.of("", "?cursor=" + cursorAfter(RECIPES / 2), "?cursor=" + cursorAfter(RECIPES - PAGE - 1))) {
            List<Long> millis = new ArrayList<>();
            for (int run = 0; run < RUNS; run++) {
                long start = System.nanoTime();
                Response response = saver.client().get("/api/v1/bookmarks" + query);
                millis.add((System.nanoTime() - start) / 1_000_000);
                assertThat(response.status()).as(response.body()).isEqualTo(200);
                assertThat(response.json().path("items").size()).isEqualTo(PAGE);
            }
            Collections.sort(millis);

            long p95 = millis.get((int) Math.ceil(RUNS * 0.95) - 1);
            assertThat(p95).as("95th percentile ms of %s", query).isLessThan(1000);
        }
    }

    @Test
    void theQueryUsesTheSavedIndex() {
        String plan = String.join("\n", jdbc.queryForList("""
                        EXPLAIN SELECT r.id, r.name, r.classification, r.prep_minutes, r.cook_minutes,
                                       u.username, b.created_at
                                  FROM bookmark b
                                  JOIN recipe r ON r.id = b.recipe_id AND r.visibility = 'PUBLIC'
                                  JOIN user_account u ON u.id = r.owner_id
                                 WHERE b.user_id = '%s'
                                 ORDER BY b.created_at DESC, b.recipe_id DESC LIMIT 21
                        """.formatted(saver.id()), String.class));

        assertThat(plan).contains("bookmark_user_saved_idx");
    }
}
