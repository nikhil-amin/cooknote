package com.nikhilamin.cooknote.admin;

import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.account.ApiClient.Response;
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
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * SC-006: with 10,000 users and 100,000 submissions, the dashboard and the status lists answer in
 * under two seconds, and a list uses its index (research R8).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestcontainer.class)
class AdminPerformanceIT {

    private static final int RUNS = 20;
    private static final String MARK = "Bulk_";
    private static final List<String> STATUSES = List.of("PENDING_ANALYSIS", "PROCESSING", "FAILED", "ANALYSIS_READY");

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    void seed() {
        String run = UUID.randomUUID().toString().substring(0, 6);
        jdbc.update("""
                INSERT INTO user_account (id, username, password_hash, role, created_at)
                SELECT gen_random_uuid(), ? || n, '{argon2}not-a-real-hash', 'USER', now()
                  FROM generate_series(1, 10000) AS n
                """, MARK + run + "_");
        // Ten each, spread over the four unfinished statuses, one change a second apart.
        jdbc.update("""
                INSERT INTO submission (id, owner_id, original_text, status, created_at, status_changed_at,
                        attempt_count, next_attempt_trigger, lease_expires_at, last_failed_at,
                        last_failure_category, draft)
                SELECT gen_random_uuid(), u.id, repeat('two onions ', 30), s.status, s.at, s.at, 1, 'SUBMISSION',
                       CASE WHEN s.status = 'PROCESSING' THEN now() + interval '1 day' END,
                       CASE WHEN s.status = 'FAILED' THEN s.at END,
                       CASE WHEN s.status = 'FAILED' THEN 'PROVIDER_ERROR' END,
                       CASE WHEN s.status = 'ANALYSIS_READY' THEN '{}'::jsonb END
                  FROM (SELECT id, row_number() OVER () AS u_no FROM user_account WHERE username LIKE ?) u
                 CROSS JOIN LATERAL (
                       SELECT (ARRAY['PENDING_ANALYSIS', 'PROCESSING', 'FAILED', 'ANALYSIS_READY'])[n % 4 + 1]
                                      AS status,
                              timestamptz '2025-01-01' + make_interval(secs => u.u_no * 10 + n) AS at
                         FROM generate_series(1, 10) AS n) s
                """, MARK + run + "_%");
        jdbc.execute("VACUUM ANALYZE submission");
        jdbc.execute("VACUUM ANALYZE user_account");
    }

    /** The submissions go with their accounts. */
    @AfterEach
    void removeTheData() {
        jdbc.update("DELETE FROM user_account WHERE username LIKE 'Bulk\\_%'");
    }

    private static void assertFast(ApiClient admin, String path) {
        List<Long> millis = new ArrayList<>();
        for (int run = 0; run < RUNS; run++) {
            long start = System.nanoTime();
            Response response = admin.get(path);
            millis.add((System.nanoTime() - start) / 1_000_000);
            assertThat(response.status()).as(response.body()).isEqualTo(200);
        }
        Collections.sort(millis);
        long p95 = millis.get((int) Math.ceil(RUNS * 0.95) - 1);
        assertThat(p95).as("95th percentile ms of %s", path).isLessThan(2000);
    }

    @Test
    void theDashboardAndTheListsAnswerWithinTwoSeconds() {
        try (ApiClient admin = AdminTestSupport.newAdmin(port, jdbc, passwordEncoder, "Perf")) {
            assertFast(admin, "/api/v1/admin/dashboard");
            for (String status : STATUSES) {
                String first = "/api/v1/admin/submissions?status=" + status;
                assertFast(admin, first);

                String path = first;
                for (int page = 2; page <= 5; page++) {
                    String cursor = admin.get(path).json().path("nextCursor").asString();
                    assertThat(cursor).as("page %d of %s", page, status).isNotBlank();
                    path = first + "&cursor=" + cursor;
                }
                assertFast(admin, path);
            }
        }
    }

    @Test
    void aListUsesItsIndex() {
        String plan = String.join("\n", jdbc.queryForList("""
                        EXPLAIN SELECT s.id, s.status, u.username
                                  FROM submission s
                                  JOIN user_account u ON u.id = s.owner_id
                                 WHERE s.status = 'FAILED'
                                   AND s.status IN ('PENDING_ANALYSIS', 'PROCESSING', 'FAILED', 'ANALYSIS_READY')
                                 ORDER BY s.status_changed_at DESC, s.id DESC
                                 LIMIT 21
                        """, String.class));

        assertThat(plan).contains("submission_status_changed_idx");
    }
}
