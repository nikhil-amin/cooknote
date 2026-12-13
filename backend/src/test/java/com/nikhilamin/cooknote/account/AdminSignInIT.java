package com.nikhilamin.cooknote.account;

import static com.nikhilamin.cooknote.admin.AdminTestSupport.PASSWORD;
import static com.nikhilamin.cooknote.admin.AdminTestSupport.auditEntries;
import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.admin.AdminTestSupport;
import com.nikhilamin.cooknote.admin.AdminTestSupport.AuditRow;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Administrator sign-in, sign-out and password change, and their audit entries (FR-008, FR-018). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestcontainer.class)
class AdminSignInIT {

    private static final String NEW_PASSWORD = "braised-fennel-and-orange-7";

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private static AuditRow entry(UUID admin, String action, String outcome, String reason) {
        return new AuditRow("ADMIN", admin, action, null, null, outcome, reason);
    }

    private String newAdminName() {
        return AdminTestSupport.insertAdmin(jdbc, passwordEncoder, "Keeper");
    }

    private Response changePassword(ApiClient client, String current, String next, String confirmation) {
        return client.put(
                "/api/v1/account/password",
                Map.of(
                        "currentPassword", current,
                        "newPassword", next,
                        "newPasswordConfirmation", confirmation));
    }

    @Test
    void signingInAndOutIsAudited() {
        String username = newAdminName();
        UUID id = AdminTestSupport.idOf(jdbc, username);
        try (ApiClient client = new ApiClient(port)) {
            assertThat(client.login(username, "not-the-password-1").status()).isEqualTo(401);
            assertThat(auditEntries(jdbc, id)).isEmpty();

            assertThat(client.login(username, PASSWORD).status()).isEqualTo(200);
            assertThat(auditEntries(jdbc, id)).containsExactly(entry(id, "SIGN_IN", "SUCCESS", null));

            assertThat(client.logout().status()).isEqualTo(204);
            assertThat(client.logout().status()).isEqualTo(204);
            assertThat(auditEntries(jdbc, id))
                    .containsExactly(entry(id, "SIGN_IN", "SUCCESS", null), entry(id, "SIGN_OUT", "SUCCESS", null));
        }
    }

    @Test
    void aUsersSignInAndOutAreNotAudited() {
        String username = ApiClient.uniqueUsername("Plain");
        try (ApiClient client = new ApiClient(port)) {
            client.register(username, PASSWORD);
            UUID id = AdminTestSupport.idOf(jdbc, username);
            client.logout();
            client.login(username, PASSWORD);
            changePassword(client, PASSWORD, NEW_PASSWORD, NEW_PASSWORD);
            client.logout();

            assertThat(auditEntries(jdbc, id)).isEmpty();
        }
    }

    @Test
    void aPasswordChangeIsAuditedAndEndsOtherSessions() {
        String username = newAdminName();
        UUID id = AdminTestSupport.idOf(jdbc, username);
        try (ApiClient here = AdminTestSupport.signIn(port, username);
                ApiClient there = AdminTestSupport.signIn(port, username)) {
            assertThat(changePassword(here, PASSWORD, NEW_PASSWORD, NEW_PASSWORD)
                            .status())
                    .isEqualTo(204);

            assertThat(there.get("/api/v1/account").status()).isEqualTo(401);
            assertThat(here.get("/api/v1/account").status()).isEqualTo(200);
            assertThat(auditEntries(jdbc, id)).last().isEqualTo(entry(id, "PASSWORD_CHANGED", "SUCCESS", null));
        }
    }

    @Test
    void aRefusedPasswordChangeIsAudited() {
        String username = newAdminName();
        UUID id = AdminTestSupport.idOf(jdbc, username);
        try (ApiClient client = AdminTestSupport.signIn(port, username)) {
            assertThat(changePassword(client, "not-the-password-1", NEW_PASSWORD, NEW_PASSWORD)
                            .code())
                    .isEqualTo("CURRENT_PASSWORD_INCORRECT");
            assertThat(changePassword(client, PASSWORD, "short", "short").code())
                    .isEqualTo("VALIDATION_FAILED");

            assertThat(auditEntries(jdbc, id))
                    .containsExactly(
                            entry(id, "SIGN_IN", "SUCCESS", null),
                            entry(id, "PASSWORD_CHANGED", "REFUSED", "CURRENT_PASSWORD_INCORRECT"),
                            entry(id, "PASSWORD_CHANGED", "REFUSED", "VALIDATION_FAILED"));
        }
    }
}
