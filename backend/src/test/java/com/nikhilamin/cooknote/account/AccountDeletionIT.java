package com.nikhilamin.cooknote.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/** Spec US5 scenarios 1–5, FR-016, FR-023, SC-009. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestcontainer.class)
class AccountDeletionIT {

    private static final String PASSWORD = "simmering-tomatoes-42";

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @MockitoSpyBean
    private AccountSessions accountSessions;

    private String username;

    @BeforeEach
    void createAccount() {
        username = ApiClient.uniqueUsername("Leaver");
        try (ApiClient client = new ApiClient(port)) {
            assertThat(client.register(username, PASSWORD).status()).isEqualTo(201);
            assertThat(client.logout().status()).isEqualTo(204);
        }
    }

    @Test
    void deletionRemovesTheAccountAndEverySession() {
        try (ApiClient deviceA = signedIn();
                ApiClient deviceB = signedIn()) {
            UUID id = idOf(username);
            assertThat(sessionCount(id)).isEqualTo(2);

            Response response = delete(deviceA, PASSWORD);

            assertThat(response.status()).isEqualTo(204);
            assertThat(response.setCookies())
                    .anySatisfy(cookie -> assertThat(cookie)
                            .startsWith(ApiClient.SESSION_COOKIE + "=")
                            .containsIgnoringCase("Max-Age=0"));
            assertThat(deviceA.get("/api/v1/account").status()).isEqualTo(401);
            assertThat(deviceB.get("/api/v1/account").status()).isEqualTo(401);
            assertThat(accountCount(id)).isZero();
            assertThat(sessionCount(id)).isZero();
        }

        try (ApiClient client = new ApiClient(port)) {
            Response login = client.login(username, PASSWORD);
            assertThat(login.status()).isEqualTo(401);
            assertThat(login.code()).isEqualTo("INVALID_CREDENTIALS");
        }
        try (ApiClient client = new ApiClient(port)) {
            assertThat(client.register(username, PASSWORD).status()).isEqualTo(201);
        }
    }

    @Test
    void wrongPasswordChangesNothing() {
        try (ApiClient client = signedIn()) {
            UUID id = idOf(username);

            Response response = delete(client, "not-the-password");

            assertThat(response.status()).isEqualTo(400);
            assertThat(response.code()).isEqualTo("CURRENT_PASSWORD_INCORRECT");
            assertThat(accountCount(id)).isEqualTo(1);
            assertThat(client.get("/api/v1/account").status()).isEqualTo(200);
        }
    }

    @Test
    void missingPasswordIsAFieldError() {
        try (ApiClient client = signedIn()) {
            Response response = client.post("/api/v1/account/deletion", Map.of());

            assertThat(response.status()).isEqualTo(400);
            assertThat(response.code()).isEqualTo("VALIDATION_FAILED");
        }
    }

    @Test
    void aFailureAfterTheSessionDeleteRollsBackEverything() {
        doAnswer(invocation -> {
                    invocation.callRealMethod();
                    throw new RuntimeException("simulated failure after deleting sessions");
                })
                .when(accountSessions)
                .deleteAll(any());

        try (ApiClient deviceA = signedIn();
                ApiClient deviceB = signedIn()) {
            UUID id = idOf(username);
            int sessionsBefore = sessionCount(id);

            Response response = delete(deviceA, PASSWORD);

            assertThat(response.status()).isEqualTo(500);
            assertThat(accountCount(id)).isEqualTo(1);
            assertThat(sessionCount(id)).isEqualTo(sessionsBefore);
            assertThat(deviceB.get("/api/v1/account").status()).isEqualTo(200);
        }
    }

    @Test
    void requiresSignIn() {
        try (ApiClient client = new ApiClient(port)) {
            assertThat(delete(client, PASSWORD).status()).isEqualTo(401);
        }
    }

    private ApiClient signedIn() {
        ApiClient client = new ApiClient(port);
        assertThat(client.login(username, PASSWORD).status()).isEqualTo(200);
        return client;
    }

    private static Response delete(ApiClient client, String password) {
        return client.post("/api/v1/account/deletion", Map.of("password", password));
    }

    private UUID idOf(String name) {
        return jdbc.queryForObject("SELECT id FROM user_account WHERE username = ?", UUID.class, name);
    }

    private int accountCount(UUID id) {
        return jdbc.queryForObject("SELECT count(*) FROM user_account WHERE id = ?", Integer.class, id);
    }

    private int sessionCount(UUID id) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM spring_session WHERE principal_name = ?", Integer.class, id.toString());
    }
}
