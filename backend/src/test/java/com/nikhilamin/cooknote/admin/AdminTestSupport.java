package com.nikhilamin.cooknote.admin;

import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.submission.AnalysisWorker;
import com.nikhilamin.cooknote.submission.SubmissionTestSupport;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Helpers for administrator tests. Administrators are inserted directly, because the application
 * has no way to create one besides the bootstrap, and must not get one (ADR-0012).
 */
public final class AdminTestSupport {

    public static final String PASSWORD = SubmissionTestSupport.PASSWORD;

    private AdminTestSupport() {}

    /** A new administrator row; returns its username. */
    public static String insertAdmin(JdbcTemplate jdbc, PasswordEncoder encoder, String prefix) {
        String username = ApiClient.uniqueUsername(prefix);
        jdbc.update(
                "INSERT INTO user_account (id, username, password_hash, role, created_at)"
                        + " VALUES (gen_random_uuid(), ?, ?, 'ADMIN', now())",
                username,
                encoder.encode(PASSWORD));
        return username;
    }

    /** A new administrator, signed in on the returned client. */
    public static ApiClient newAdmin(int port, JdbcTemplate jdbc, PasswordEncoder encoder, String prefix) {
        return signIn(port, insertAdmin(jdbc, encoder, prefix));
    }

    public static ApiClient signIn(int port, String username) {
        ApiClient client = new ApiClient(port);
        assertThat(client.login(username, PASSWORD).status()).isEqualTo(200);
        return client;
    }

    /** The account ID behind a signed-in client. */
    public static UUID accountId(JdbcTemplate jdbc, ApiClient client) {
        String username = client.get("/api/v1/account").json().path("username").asString();
        return idOf(jdbc, username);
    }

    public static UUID idOf(JdbcTemplate jdbc, String username) {
        return jdbc.queryForObject("SELECT id FROM user_account WHERE username = ?", UUID.class, username);
    }

    /** One audit row. */
    public record AuditRow(
            String actorKind,
            @Nullable UUID actorId,
            String action,
            @Nullable String targetType,
            @Nullable UUID targetId,
            String outcome,
            @Nullable String reason) {}

    /** The entries written by one actor, oldest first. */
    public static List<AuditRow> auditEntries(JdbcTemplate jdbc, UUID actorId) {
        return audit(jdbc, "actor_id", actorId);
    }

    /** The entries about one target, oldest first. */
    public static List<AuditRow> auditEntriesFor(JdbcTemplate jdbc, UUID targetId) {
        return audit(jdbc, "target_id", targetId);
    }

    private static List<AuditRow> audit(JdbcTemplate jdbc, String column, UUID value) {
        return jdbc.query(
                "SELECT * FROM audit_entry WHERE " + column + " = ? ORDER BY occurred_at",
                (rs, n) -> new AuditRow(
                        rs.getString("actor_kind"),
                        rs.getObject("actor_id", UUID.class),
                        rs.getString("action"),
                        rs.getString("target_type"),
                        rs.getObject("target_id", UUID.class),
                        rs.getString("outcome"),
                        rs.getString("reason")),
                value);
    }

    /** A submission of {@code owner} whose analysis has failed, simulated by {@code #fake:<mode>}. */
    public static UUID failedSubmission(ApiClient owner, JdbcTemplate jdbc, AnalysisWorker worker, String mode) {
        UUID id = SubmissionTestSupport.submit(owner, SubmissionTestSupport.RECIPE + "\n#fake:" + mode);
        analyse(jdbc, worker, id);
        assertThat(SubmissionTestSupport.status(jdbc, id)).isEqualTo("FAILED");
        return id;
    }

    /** Runs the worker until this submission is no longer waiting; other tests may have queued some. */
    public static void analyse(JdbcTemplate jdbc, AnalysisWorker worker, UUID submission) {
        for (int i = 0; i < 50 && "PENDING_ANALYSIS".equals(SubmissionTestSupport.status(jdbc, submission)); i++) {
            worker.runOnce();
        }
    }
}
