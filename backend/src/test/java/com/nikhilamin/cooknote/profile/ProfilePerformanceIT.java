package com.nikhilamin.cooknote.profile;

import static com.nikhilamin.cooknote.profile.ProfileTestSupport.recipesPath;
import static com.nikhilamin.cooknote.profile.ProfileTestSupport.summaryPath;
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
 * SC-002: a profile answers in under a second with 1,000 public recipes for one user among 100,000
 * recipes, and its list uses its index (research R6).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestcontainer.class)
class ProfilePerformanceIT {

    private static final int RUNS = 20;
    private static final int PAGE = 20;
    private static final int USERS = 100;
    private static final int PER_USER = 1_000;
    private static final Instant BASE = Instant.parse("2025-01-01T00:00:00Z");

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    private final List<UUID> owners = new ArrayList<>();
    private UUID creator;
    private String username;

    private UUID newOwner(String name) {
        UUID owner = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO user_account (id, username, password_hash, role, created_at)
                VALUES (?, ?, '{argon2}not-a-real-hash', 'USER', now())
                """, owner, name);
        owners.add(owner);
        return owner;
    }

    @BeforeEach
    void seed() {
        username = ApiClient.uniqueUsername("Prolific");
        creator = newOwner(username);
        seedRecipes(jdbc, creator, PER_USER, "PUBLIC", BASE.plusSeconds(50_000), "VEG", "Creator dish {n}");
        // The others: half public, published both before and after the creator's recipes.
        for (int n = 1; n < USERS; n++) {
            UUID owner = newOwner(ApiClient.uniqueUsername("Crowd"));
            Instant from = BASE.plusSeconds(n * 1_000L);
            seedRecipes(jdbc, owner, PER_USER / 2, "PUBLIC", from, "VEG", "Dal number {n}");
            seedRecipes(jdbc, owner, PER_USER / 2, "PRIVATE", from, "VEG", "Family secret {n}");
        }
        jdbc.execute("VACUUM ANALYZE recipe");
        jdbc.execute("VACUUM ANALYZE user_account");
    }

    @AfterEach
    void removeTheData() {
        owners.forEach(owner -> jdbc.update("DELETE FROM user_account WHERE id = ?", owner));
        owners.clear();
    }

    /** A cursor pointing just after the creator's {@code offset}th public recipe. */
    private String cursorAfter(int offset) {
        return jdbc.queryForObject(
                "SELECT published_at, id FROM recipe WHERE owner_id = ? AND visibility = 'PUBLIC'"
                        + " ORDER BY published_at DESC, id DESC OFFSET ? LIMIT 1",
                (rs, n) -> new KeysetCursor(
                                rs.getObject("published_at", Timestamp.class).toInstant(),
                                rs.getObject("id", UUID.class))
                        .encode(),
                creator,
                offset);
    }

    @Test
    void theSummaryAndFirstMiddleAndLastPagesAnswerWithinOneSecond() {
        assertThat(jdbc.queryForObject("SELECT count(*) FROM recipe", Integer.class))
                .isGreaterThanOrEqualTo(USERS * PER_USER);
        List<String> paths = List.of(
                summaryPath(username),
                recipesPath(username),
                recipesPath(username) + "?cursor=" + cursorAfter(PER_USER / 2),
                recipesPath(username) + "?cursor=" + cursorAfter(PER_USER - PAGE - 1));
        try (ApiClient visitor = anonymous(port)) {
            for (String path : paths) {
                List<Long> millis = new ArrayList<>();
                for (int run = 0; run < RUNS; run++) {
                    long start = System.nanoTime();
                    Response response = visitor.get(path);
                    millis.add((System.nanoTime() - start) / 1_000_000);
                    assertThat(response.status()).as(response.body()).isEqualTo(200);
                }
                Collections.sort(millis);

                long p95 = millis.get((int) Math.ceil(RUNS * 0.95) - 1);
                assertThat(p95).as("95th percentile ms of %s", path).isLessThan(1000);
            }
        }
    }

    private String plan(String condition) {
        return String.join(
                "\n",
                jdbc.queryForList(
                        "EXPLAIN SELECT id, name, classification, prep_minutes, cook_minutes, published_at"
                                + " FROM recipe WHERE owner_id = '" + creator + "' AND visibility = 'PUBLIC'"
                                + condition + " ORDER BY published_at DESC, id DESC LIMIT 21",
                        String.class));
    }

    @Test
    void theListUsesTheOwnerPublicIndex() {
        assertThat(plan("")).contains("recipe_owner_public_published_idx");
        assertThat(plan(" AND (published_at, id) < (now(), '" + UUID.randomUUID() + "')"))
                .contains("recipe_owner_public_published_idx");
    }
}
