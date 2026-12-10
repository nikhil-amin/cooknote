package com.nikhilamin.cooknote.account;

import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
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

/** Spec US4 scenarios 1–6, FR-008, FR-024, BR-01, SC-006. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestcontainer.class)
class UsernameChangeIT {

    private static final String PASSWORD = "simmering-tomatoes-42";

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void availabilityReportsFreeTakenReservedInvalidAndOwnName() {
        String own = ApiClient.uniqueUsername("Own");
        String taken = ApiClient.uniqueUsername("Taken");
        registerAndLeave(taken);
        try (ApiClient client = registered(own)) {
            assertAvailability(client, ApiClient.uniqueUsername("Free"), true, null);
            assertAvailability(client, taken.toUpperCase(Locale.ROOT), false, "UNAVAILABLE");
            assertAvailability(client, "ADMIN", false, "UNAVAILABLE");
            assertAvailability(client, "a b", false, "USERNAME_INVALID");
            assertAvailability(client, own.toLowerCase(Locale.ROOT), true, null);
        }
    }

    @Test
    void renameKeepsTheIdAndTheSession() {
        String before = ApiClient.uniqueUsername("Before");
        String after = ApiClient.uniqueUsername("After");
        try (ApiClient client = registered(before)) {
            UUID id = idOf(before);

            Response response = rename(client, after);

            assertThat(response.status()).isEqualTo(200);
            assertThat(response.json().path("username").asString()).isEqualTo(after);
            assertThat(idOf(after)).isEqualTo(id);
            assertThat(client.get("/api/v1/account").json().path("username").asString())
                    .isEqualTo(after);
        }
    }

    @Test
    void caseOnlyChangeOfOwnNameIsAccepted() {
        String name = ApiClient.uniqueUsername("cook_book");
        String recased = name.toUpperCase(Locale.ROOT);
        try (ApiClient client = registered(name)) {
            Response response = rename(client, recased);

            assertThat(response.status()).isEqualTo(200);
            assertThat(response.json().path("username").asString()).isEqualTo(recased);
        }
    }

    @Test
    void nameTakenByAnotherAccountInAnotherCaseIsUnavailable() {
        String taken = ApiClient.uniqueUsername("Taken");
        registerAndLeave(taken);
        try (ApiClient client = registered(ApiClient.uniqueUsername("Mine"))) {
            Response response = rename(client, taken.toLowerCase(Locale.ROOT));

            assertThat(response.status()).isEqualTo(409);
            assertThat(response.code()).isEqualTo("USERNAME_UNAVAILABLE");
            assertThat(rename(client, "Support").code()).isEqualTo("USERNAME_UNAVAILABLE");
        }
    }

    @Test
    void invalidNameIsAFieldError() {
        try (ApiClient client = registered(ApiClient.uniqueUsername("Valid"))) {
            Response response = rename(client, "no spaces");

            assertThat(response.status()).isEqualTo(400);
            assertThat(response.code()).isEqualTo("VALIDATION_FAILED");
            assertThat(response.json().path("errors").get(0).path("code").asString())
                    .isEqualTo("USERNAME_INVALID");
        }
    }

    @Test
    void afterRenameTheOldNameNoLongerLogsInAndCanBeRegistered() {
        String oldName = ApiClient.uniqueUsername("Old");
        String newName = ApiClient.uniqueUsername("New");
        try (ApiClient client = registered(oldName)) {
            rename(client, newName);
        }

        try (ApiClient client = new ApiClient(port)) {
            assertThat(client.login(oldName, PASSWORD).status()).isEqualTo(401);
            assertThat(client.login(newName, PASSWORD).status()).isEqualTo(200);
        }
        try (ApiClient someoneElse = new ApiClient(port)) {
            assertThat(someoneElse.register(oldName, PASSWORD).status()).isEqualTo(201);
        }
    }

    @Test
    void parallelRenamesToTheSameNameInDifferentCaseHaveOneWinner() throws Exception {
        String target = ApiClient.uniqueUsername("Same_Name");
        List<String> variants = List.of(target, target.toLowerCase(Locale.ROOT));
        List<ApiClient> clients =
                List.of(registered(ApiClient.uniqueUsername("RacerA")), registered(ApiClient.uniqueUsername("RacerB")));
        CountDownLatch start = new CountDownLatch(1);
        List<CompletableFuture<Integer>> results = new ArrayList<>();
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            for (int i = 0; i < 2; i++) {
                ApiClient client = clients.get(i);
                String variant = variants.get(i);
                results.add(CompletableFuture.supplyAsync(
                        () -> {
                            try {
                                start.await();
                            } catch (InterruptedException ex) {
                                Thread.currentThread().interrupt();
                                throw new IllegalStateException(ex);
                            }
                            return rename(client, variant).status();
                        },
                        executor));
            }
            start.countDown();
        } finally {
            clients.forEach(ApiClient::close);
        }

        assertThat(results.stream().map(CompletableFuture::join).toList()).containsExactlyInAnyOrder(200, 409);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM user_account WHERE lower(username) = lower(?)", Integer.class, target))
                .isEqualTo(1);
    }

    @Test
    void availabilityCheckIsFast() {
        try (ApiClient client = registered(ApiClient.uniqueUsername("Speedy"))) {
            availability(client, ApiClient.uniqueUsername("Warm"));

            long start = System.nanoTime();
            Response response = availability(client, ApiClient.uniqueUsername("Timed"));
            long millis = (System.nanoTime() - start) / 1_000_000;

            assertThat(response.status()).isEqualTo(200);
            assertThat(millis).isLessThan(300);
        }
    }

    @Test
    void requiresSignIn() {
        try (ApiClient client = new ApiClient(port)) {
            assertThat(availability(client, "anything").status()).isEqualTo(401);
            assertThat(rename(client, "anything").status()).isEqualTo(401);
        }
    }

    private ApiClient registered(String username) {
        ApiClient client = new ApiClient(port);
        assertThat(client.register(username, PASSWORD).status()).isEqualTo(201);
        return client;
    }

    private void registerAndLeave(String username) {
        try (ApiClient client = registered(username)) {
            client.logout();
        }
    }

    private static Response rename(ApiClient client, String username) {
        return client.put("/api/v1/account/username", Map.of("username", username));
    }

    private static Response availability(ApiClient client, String candidate) {
        return client.get("/api/v1/account/username-availability?username="
                + URLEncoder.encode(candidate, StandardCharsets.UTF_8));
    }

    private static void assertAvailability(ApiClient client, String candidate, boolean available, String reason) {
        Response response = availability(client, candidate);
        assertThat(response.status()).isEqualTo(200);
        assertThat(response.json().path("username").asString()).isEqualTo(candidate);
        assertThat(response.json().path("available").asBoolean())
                .as("available: %s", candidate)
                .isEqualTo(available);
        if (reason == null) {
            assertThat(response.json().has("reason")).isFalse();
        } else {
            assertThat(response.json().path("reason").asString()).isEqualTo(reason);
        }
    }

    private UUID idOf(String username) {
        return jdbc.queryForObject("SELECT id FROM user_account WHERE username = ?", UUID.class, username);
    }
}
