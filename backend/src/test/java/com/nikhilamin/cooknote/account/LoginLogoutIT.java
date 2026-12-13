package com.nikhilamin.cooknote.account;

import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.admin.AdminTestSupport;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Spec US2 scenarios 1–5, FR-007, FR-015, FR-018, FR-020. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestcontainer.class)
class LoginLogoutIT {

    private static final String PASSWORD = "simmering-tomatoes-42";

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void loginMatchesTheUsernameIgnoringCaseAndReturnsTheStoredName() {
        String username = ApiClient.uniqueUsername("Cook_Book");
        register(username);
        try (ApiClient client = new ApiClient(port)) {
            Response response = client.login(username.toLowerCase(Locale.ROOT), PASSWORD);

            assertThat(response.status()).isEqualTo(200);
            assertThat(response.json().path("username").asString()).isEqualTo(username);
            assertThat(response.header("Cache-Control"))
                    .hasValueSatisfying(v -> assertThat(v).contains("no-store"));
            assertThat(client.get("/api/v1/account").status()).isEqualTo(200);
        }
    }

    @Test
    void loginSessionAndAccountAnswerTheStoredRole() {
        String user = ApiClient.uniqueUsername("Plain");
        register(user);
        String admin = AdminTestSupport.insertAdmin(jdbc, passwordEncoder, "Keeper");

        for (String[] expected : new String[][] {{user, "USER"}, {admin, "ADMIN"}}) {
            try (ApiClient client = new ApiClient(port)) {
                assertThat(client.login(expected[0], PASSWORD)
                                .json()
                                .path("role")
                                .asString())
                        .isEqualTo(expected[1]);
                assertThat(client.get("/api/v1/session")
                                .json()
                                .path("account")
                                .path("role")
                                .asString())
                        .isEqualTo(expected[1]);
                assertThat(client.get("/api/v1/account").json().path("role").asString())
                        .isEqualTo(expected[1]);
            }
        }
    }

    @Test
    void aWrongPasswordLooksTheSameForAnAdministratorAndAUser() {
        String user = ApiClient.uniqueUsername("Plain");
        register(user);
        String admin = AdminTestSupport.insertAdmin(jdbc, passwordEncoder, "Keeper");

        try (ApiClient client = new ApiClient(port)) {
            ApiClient.Response asUser = client.login(user, "not-the-password-1");
            ApiClient.Response asAdmin = client.login(admin, "not-the-password-1");

            assertThat(asAdmin.status()).isEqualTo(401);
            assertThat(asAdmin.body()).isEqualTo(asUser.body());
        }
    }

    @Test
    void theSessionIdAndCsrfTokenChangeAtLogin() {
        String username = ApiClient.uniqueUsername("Rotate");
        try (ApiClient client = new ApiClient(port)) {
            client.register(username, PASSWORD);
            String sessionBefore = client.sessionCookie().orElseThrow();
            String csrfBefore = client.csrfToken().orElseThrow();

            assertThat(client.login(username, PASSWORD).status()).isEqualTo(200);

            assertThat(client.sessionCookie())
                    .hasValueSatisfying(v -> assertThat(v).isNotEqualTo(sessionBefore));
            assertThat(client.csrfToken()).hasValueSatisfying(v -> assertThat(v).isNotEqualTo(csrfBefore));
            try (ApiClient stale = new ApiClient(port)) {
                stale.setSessionCookie(sessionBefore);
                assertThat(stale.get("/api/v1/account").status()).isEqualTo(401);
            }
        }
    }

    @Test
    void wrongPasswordAndUnknownUsernameGiveTheSameResponse() {
        String username = ApiClient.uniqueUsername("Known");
        register(username);
        try (ApiClient client = new ApiClient(port)) {
            Response wrongPassword = client.login(username, "not-the-password-1");
            Response unknownUser = client.login(ApiClient.uniqueUsername("Nobody"), PASSWORD);

            assertThat(wrongPassword.status()).isEqualTo(401);
            assertThat(wrongPassword.code()).isEqualTo("INVALID_CREDENTIALS");
            assertThat(wrongPassword.json().path("detail").asString())
                    .isEqualTo("The username or password is incorrect.");
            assertThat(unknownUser.status()).isEqualTo(401);
            assertThat(unknownUser.body()).isEqualTo(wrongPassword.body());
            assertThat(client.sessionCookie()).isEmpty();
        }
    }

    @Test
    void blankFieldsAreRequired() {
        try (ApiClient client = new ApiClient(port)) {
            Response response = client.post("/api/v1/session", Map.of("username", "", "password", ""));

            assertThat(response.status()).isEqualTo(400);
            assertThat(response.code()).isEqualTo("VALIDATION_FAILED");
            assertThat(response.json().path("errors").size()).isEqualTo(2);
        }
    }

    @Test
    void logoutEndsTheSessionAndIsIdempotent() {
        String username = ApiClient.uniqueUsername("Leaver");
        try (ApiClient client = new ApiClient(port)) {
            client.register(username, PASSWORD);
            String oldCookie = client.sessionCookie().orElseThrow();

            Response logout = client.logout();

            assertThat(logout.status()).isEqualTo(204);
            assertThat(client.sessionCookie()).isEmpty();
            try (ApiClient stale = new ApiClient(port)) {
                stale.setSessionCookie(oldCookie);
                assertThat(stale.get("/api/v1/account").status()).isEqualTo(401);
            }
            assertThat(client.get("/api/v1/account").status()).isEqualTo(401);
            assertThat(client.get("/api/v1/session")
                            .json()
                            .path("authenticated")
                            .asBoolean())
                    .isFalse();

            assertThat(client.logout().status()).isEqualTo(204);
        }
    }

    @Test
    void logoutEndsOnlyTheCurrentSession() {
        String username = ApiClient.uniqueUsername("TwoDevices");
        register(username);
        try (ApiClient laptop = new ApiClient(port);
                ApiClient phone = new ApiClient(port)) {
            laptop.login(username, PASSWORD);
            phone.login(username, PASSWORD);

            laptop.logout();

            assertThat(laptop.get("/api/v1/account").status()).isEqualTo(401);
            assertThat(phone.get("/api/v1/account").status()).isEqualTo(200);
        }
    }

    @Test
    void logoutWithoutCsrfTokenIsRefused() {
        String username = ApiClient.uniqueUsername("NoCsrf");
        try (ApiClient client = new ApiClient(port)) {
            client.register(username, PASSWORD);

            Response response = client.sendWithoutCsrf("DELETE", "/api/v1/session", null);

            assertThat(response.status()).isEqualTo(403);
            assertThat(response.code()).isEqualTo("CSRF_TOKEN_INVALID");
            assertThat(client.get("/api/v1/account").status()).isEqualTo(200);
        }
    }

    private void register(String username) {
        try (ApiClient client = new ApiClient(port)) {
            assertThat(client.register(username, PASSWORD).status()).isEqualTo(201);
        }
    }
}
