package com.nikhilamin.cooknote.admin;

import static com.nikhilamin.cooknote.admin.AdminTestSupport.auditEntries;
import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.submission.AnalysisWorker;
import com.nikhilamin.cooknote.submission.SubmissionTestSupport;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

/** The configured retry limit over the API (FR-016, NFR-SEC-05). */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "cooknote.admin.retry-limit-per-minute=2")
@Import(PostgresTestcontainer.class)
class AdminRetryThrottleIT {

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private AnalysisWorker worker;

    @Test
    void theRequestOverTheLimitIsRefusedAuditedAndChangesNothing() {
        try (ApiClient admin = AdminTestSupport.newAdmin(port, jdbc, passwordEncoder, "Busy");
                ApiClient owner = SubmissionTestSupport.newUser(port, "Owner")) {
            UUID adminId = AdminTestSupport.accountId(jdbc, admin);
            UUID id = AdminTestSupport.failedSubmission(owner, jdbc, worker, "provider-error");
            String path = "/api/v1/admin/submissions/" + id + "/retry";
            assertThat(admin.post(path, null).status()).isEqualTo(202);
            AdminTestSupport.analyse(jdbc, worker, id);
            assertThat(admin.post(path, null).status()).isEqualTo(202);
            AdminTestSupport.analyse(jdbc, worker, id);
            Map<String, Object> before = jdbc.queryForMap("SELECT * FROM submission WHERE id = ?", id);

            Response response = admin.post(path, null);

            assertThat(response.status()).isEqualTo(429);
            assertThat(response.code()).isEqualTo("ADMIN_RETRY_THROTTLED");
            long seconds = response.json().path("retryAfterSeconds").asLong();
            assertThat(seconds).isBetween(1L, 60L);
            assertThat(response.header("Retry-After")).contains(Long.toString(seconds));
            assertThat(jdbc.queryForMap("SELECT * FROM submission WHERE id = ?", id))
                    .isEqualTo(before);
            assertThat(auditEntries(jdbc, adminId)).last().satisfies(entry -> {
                assertThat(entry.action()).isEqualTo("RETRY_REQUESTED");
                assertThat(entry.targetId()).isEqualTo(id);
                assertThat(entry.outcome()).isEqualTo("REFUSED");
                assertThat(entry.reason()).isEqualTo("ADMIN_RETRY_THROTTLED");
            });
        }
    }
}
