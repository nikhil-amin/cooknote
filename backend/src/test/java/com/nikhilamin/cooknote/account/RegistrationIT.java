package com.nikhilamin.cooknote.account;

import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** Spec US1 scenarios 1–8, FR-001–FR-006, FR-018, SC-006. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestcontainer.class)
class RegistrationIT {

    private static final String PASSWORD = "simmering-tomatoes-42";

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void registersAUserAccountAndSignsIn() {
        String username = ApiClient.uniqueUsername("Cook");
        try (ApiClient client = new ApiClient(port)) {
            Response response = client.register(username, PASSWORD);

            assertThat(response.status()).isEqualTo(201);
            assertThat(response.json().path("username").asString()).isEqualTo(username);
            assertThat(response.json().path("role").asString()).isEqualTo("USER");
            assertThat(response.json().size()).isEqualTo(2);
            assertThat(response.header("Cache-Control"))
                    .hasValueSatisfying(v -> assertThat(v).contains("no-store"));

            Map<String, Object> row = jdbc.queryForMap(
                    "SELECT role, password_hash, version FROM user_account WHERE username = ?", username);
            assertThat(row.get("role")).isEqualTo("USER");
            assertThat((String) row.get("password_hash")).startsWith("{argon2}$argon2id$");
            assertThat((String) row.get("password_hash")).doesNotContain(PASSWORD);
            assertThat(row.get("version")).isEqualTo(0L);

            assertThat(client.sessionCookie()).isPresent();
            Response account = client.get("/api/v1/account");
            assertThat(account.status()).isEqualTo(200);
            assertThat(account.json().path("username").asString()).isEqualTo(username);
            assertThat(account.json().path("role").asString()).isEqualTo("USER");

            Response session = client.get("/api/v1/session");
            assertThat(session.json().path("authenticated").asBoolean()).isTrue();
            assertThat(session.json().path("account").path("username").asString())
                    .isEqualTo(username);
            assertThat(session.json().path("account").path("role").asString()).isEqualTo("USER");
        }
    }

    @Test
    void roleInTheBodyIsIgnored() {
        String username = ApiClient.uniqueUsername("Role");
        try (ApiClient client = new ApiClient(port)) {
            Response response = client.post(
                    "/api/v1/accounts",
                    Map.of(
                            "username", username,
                            "password", PASSWORD,
                            "passwordConfirmation", PASSWORD,
                            "role", "ADMIN"));

            assertThat(response.status()).isEqualTo(201);
            assertThat(jdbc.queryForObject("SELECT role FROM user_account WHERE username = ?", String.class, username))
                    .isEqualTo("USER");
        }
    }

    @Test
    void aPlantedSessionIdIsNotAdopted() {
        String username = ApiClient.uniqueUsername("Fix");
        String planted =
                Base64.getEncoder().encodeToString(UUID.randomUUID().toString().getBytes(StandardCharsets.UTF_8));
        try (ApiClient client = new ApiClient(port)) {
            client.setSessionCookie(planted);

            assertThat(client.register(username, PASSWORD).status()).isEqualTo(201);

            assertThat(client.sessionCookie())
                    .hasValueSatisfying(v -> assertThat(v).isNotEqualTo(planted));
            assertThat(client.get("/api/v1/account").status()).isEqualTo(200);
        }
    }

    @Test
    void theCsrfTokenChangesAtRegistration() {
        String username = ApiClient.uniqueUsername("Csrf");
        try (ApiClient client = new ApiClient(port)) {
            client.get("/api/v1/session");
            String before = client.csrfToken().orElseThrow();

            client.register(username, PASSWORD);

            assertThat(client.csrfToken()).hasValueSatisfying(v -> assertThat(v).isNotEqualTo(before));
        }
    }

    @Test
    void usernameTakenInAnotherCaseIsUnavailable() {
        String username = ApiClient.uniqueUsername("Cook_Book");
        try (ApiClient first = new ApiClient(port);
                ApiClient second = new ApiClient(port)) {
            assertThat(first.register(username, PASSWORD).status()).isEqualTo(201);

            Response response = second.register(username.toLowerCase(Locale.ROOT), PASSWORD);

            assertThat(response.status()).isEqualTo(409);
            assertThat(response.code()).isEqualTo("USERNAME_UNAVAILABLE");
            assertThat(response.json().path("field").asString()).isEqualTo("username");
            assertThat(response.json().path("detail").asString()).isEqualTo("This username is not available.");
            assertThat(second.sessionCookie()).isEmpty();
        }
    }

    @Test
    void reservedUsernameIsUnavailable() {
        try (ApiClient client = new ApiClient(port)) {
            Response response = client.register("Admin", PASSWORD);

            assertThat(response.status()).isEqualTo(409);
            assertThat(response.code()).isEqualTo("USERNAME_UNAVAILABLE");
        }
    }

    @Test
    void everyRuleViolationIsReportedOnItsField() {
        try (ApiClient client = new ApiClient(port)) {
            Response response = client.post(
                    "/api/v1/accounts",
                    Map.of("username", "a b", "password", "short", "passwordConfirmation", "other"));

            assertThat(response.status()).isEqualTo(400);
            assertThat(response.code()).isEqualTo("VALIDATION_FAILED");
            assertThat(fieldCodes(response))
                    .containsExactlyInAnyOrder(
                            "username:USERNAME_INVALID",
                            "password:PASSWORD_TOO_SHORT",
                            "passwordConfirmation:PASSWORD_CONFIRMATION_MISMATCH");
        }
    }

    @Test
    void commonPasswordAndPasswordEqualToUsernameAreRejected() {
        String username = ApiClient.uniqueUsername("Same");
        try (ApiClient client = new ApiClient(port)) {
            assertThat(fieldCodes(client.register(ApiClient.uniqueUsername("Weak"), "Password1")))
                    .containsExactly("password:PASSWORD_TOO_COMMON");
            assertThat(fieldCodes(client.register(username, username.toUpperCase(Locale.ROOT))))
                    .containsExactly("password:PASSWORD_MATCHES_USERNAME");
            assertThat(fieldCodes(client.register(ApiClient.uniqueUsername("Long"), "x".repeat(129))))
                    .containsExactly("password:PASSWORD_TOO_LONG");
        }
    }

    @Test
    void missingFieldsAreRequired() {
        try (ApiClient client = new ApiClient(port)) {
            Response response = client.post("/api/v1/accounts", Map.of("username", " "));

            assertThat(response.status()).isEqualTo(400);
            assertThat(fieldCodes(response))
                    .containsExactlyInAnyOrder(
                            "username:REQUIRED", "password:REQUIRED", "passwordConfirmation:REQUIRED");
        }
    }

    @Test
    void registeringWhileSignedInIsForbidden() {
        try (ApiClient client = new ApiClient(port)) {
            assertThat(client.register(ApiClient.uniqueUsername("First"), PASSWORD)
                            .status())
                    .isEqualTo(201);

            Response response = client.register(ApiClient.uniqueUsername("Second"), PASSWORD);

            assertThat(response.status()).isEqualTo(403);
            assertThat(response.code()).isEqualTo("ALREADY_AUTHENTICATED");
        }
    }

    @Test
    void parallelRegistrationsOfTheSameNameInDifferentCaseHaveOneWinner() throws Exception {
        String name = ApiClient.uniqueUsername("Same_Name");
        List<String> variants = List.of(name, name.toLowerCase(Locale.ROOT));
        CountDownLatch start = new CountDownLatch(1);
        List<CompletableFuture<Integer>> results = new ArrayList<>();
        try (ExecutorService executor = Executors.newFixedThreadPool(variants.size())) {
            for (String variant : variants) {
                results.add(CompletableFuture.supplyAsync(
                        () -> {
                            try (ApiClient client = new ApiClient(port)) {
                                client.get("/api/v1/session");
                                start.await();
                                return client.register(variant, PASSWORD).status();
                            } catch (InterruptedException ex) {
                                Thread.currentThread().interrupt();
                                throw new IllegalStateException(ex);
                            }
                        },
                        executor));
            }
            start.countDown();
        }

        List<Integer> statuses = results.stream().map(CompletableFuture::join).toList();
        assertThat(statuses).containsExactlyInAnyOrder(201, 409);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM user_account WHERE lower(username) = lower(?)", Integer.class, name))
                .isEqualTo(1);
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
