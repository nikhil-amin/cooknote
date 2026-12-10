package com.nikhilamin.cooknote.account;

import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** Spec US3 scenarios 1–5, FR-013, FR-020, SC-004. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestcontainer.class)
class PasswordChangeIT {

    private static final String OLD_PASSWORD = "simmering-tomatoes-42";
    private static final String NEW_PASSWORD = "roasted-peppers-and-garlic";

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    private String username;

    @BeforeEach
    void createAccount() {
        username = ApiClient.uniqueUsername("Changer");
        try (ApiClient client = new ApiClient(port)) {
            assertThat(client.register(username, OLD_PASSWORD).status()).isEqualTo(201);
        }
    }

    @Test
    void changeEndsOtherSessionsAndKeepsThisDeviceSignedInWithANewSession() {
        try (ApiClient deviceA = signedIn();
                ApiClient deviceB = signedIn()) {
            String sessionBefore = deviceA.sessionCookie().orElseThrow();
            String csrfBefore = deviceA.csrfToken().orElseThrow();
            String hashBefore = storedHash();

            Response response = changePassword(deviceA, OLD_PASSWORD, NEW_PASSWORD, NEW_PASSWORD);

            assertThat(response.status()).isEqualTo(204);
            assertThat(deviceB.get("/api/v1/account").status()).isEqualTo(401);
            assertThat(deviceA.get("/api/v1/account").status()).isEqualTo(200);
            assertThat(deviceA.sessionCookie())
                    .hasValueSatisfying(v -> assertThat(v).isNotEqualTo(sessionBefore));
            assertThat(deviceA.csrfToken())
                    .hasValueSatisfying(v -> assertThat(v).isNotEqualTo(csrfBefore));
            assertThat(storedHash()).isNotEqualTo(hashBefore).startsWith("{argon2}");

            try (ApiClient stale = new ApiClient(port)) {
                stale.setSessionCookie(sessionBefore);
                assertThat(stale.get("/api/v1/account").status()).isEqualTo(401);
            }
            // The renewed CSRF token works for the next state-changing request.
            assertThat(deviceA.logout().status()).isEqualTo(204);
        }
    }

    @Test
    void onlyTheNewPasswordWorksAfterwards() {
        try (ApiClient client = signedIn()) {
            changePassword(client, OLD_PASSWORD, NEW_PASSWORD, NEW_PASSWORD);
        }
        try (ApiClient client = new ApiClient(port)) {
            assertThat(client.login(username, OLD_PASSWORD).status()).isEqualTo(401);
            assertThat(client.login(username, NEW_PASSWORD).status()).isEqualTo(200);
        }
    }

    @Test
    void wrongCurrentPasswordChangesNothing() {
        try (ApiClient deviceA = signedIn();
                ApiClient deviceB = signedIn()) {
            String hashBefore = storedHash();

            Response response = changePassword(deviceA, "not-my-password-1", NEW_PASSWORD, NEW_PASSWORD);

            assertThat(response.status()).isEqualTo(400);
            assertThat(response.code()).isEqualTo("CURRENT_PASSWORD_INCORRECT");
            assertThat(storedHash()).isEqualTo(hashBefore);
            assertThat(deviceA.get("/api/v1/account").status()).isEqualTo(200);
            assertThat(deviceB.get("/api/v1/account").status()).isEqualTo(200);
        }
    }

    @Test
    void reusingTheCurrentPasswordIsRejected() {
        try (ApiClient client = signedIn()) {
            String hashBefore = storedHash();

            Response response = changePassword(client, OLD_PASSWORD, OLD_PASSWORD, OLD_PASSWORD);

            assertThat(response.status()).isEqualTo(400);
            assertThat(fieldCodes(response)).containsExactly("newPassword:PASSWORD_UNCHANGED");
            assertThat(storedHash()).isEqualTo(hashBefore);
        }
    }

    @Test
    void newPasswordRulesApply() {
        try (ApiClient client = signedIn()) {
            String hashBefore = storedHash();

            assertThat(fieldCodes(changePassword(client, OLD_PASSWORD, "password1", "password1")))
                    .containsExactly("newPassword:PASSWORD_TOO_COMMON");
            String sameAsName = username.toUpperCase(Locale.ROOT);
            assertThat(fieldCodes(changePassword(client, OLD_PASSWORD, sameAsName, sameAsName)))
                    .containsExactly("newPassword:PASSWORD_MATCHES_USERNAME");
            assertThat(fieldCodes(changePassword(client, OLD_PASSWORD, NEW_PASSWORD, NEW_PASSWORD + "x")))
                    .containsExactly("newPasswordConfirmation:PASSWORD_CONFIRMATION_MISMATCH");
            assertThat(fieldCodes(changePassword(client, OLD_PASSWORD, "short", "short")))
                    .containsExactly("newPassword:PASSWORD_TOO_SHORT");
            assertThat(storedHash()).isEqualTo(hashBefore);
        }
    }

    @Test
    void requiresSignIn() {
        try (ApiClient client = new ApiClient(port)) {
            Response response = changePassword(client, OLD_PASSWORD, NEW_PASSWORD, NEW_PASSWORD);

            assertThat(response.status()).isEqualTo(401);
            assertThat(response.code()).isEqualTo("NOT_AUTHENTICATED");
        }
    }

    private ApiClient signedIn() {
        ApiClient client = new ApiClient(port);
        assertThat(client.login(username, OLD_PASSWORD).status()).isEqualTo(200);
        return client;
    }

    private static Response changePassword(ApiClient client, String current, String next, String confirmation) {
        return client.put(
                "/api/v1/account/password",
                Map.of("currentPassword", current, "newPassword", next, "newPasswordConfirmation", confirmation));
    }

    private String storedHash() {
        return jdbc.queryForObject("SELECT password_hash FROM user_account WHERE username = ?", String.class, username);
    }

    private static List<String> fieldCodes(Response response) {
        List<String> codes = new ArrayList<>();
        response.json()
                .path("errors")
                .forEach(error -> codes.add(error.path("field").asString() + ":"
                        + error.path("code").asString()));
        return codes;
    }
}
