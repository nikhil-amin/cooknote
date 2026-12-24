package com.nikhilamin.cooknote.account;

import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

/**
 * Login throttling. Uses its own context with the production per-username limit (5) and a per-client
 * limit high enough that failures here never affect other test classes.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestcontainer.class)
@TestPropertySource(
        properties = {
            "cooknote.login-throttle.max-failures-per-client=100",
            "cooknote.login-throttle.max-failures-per-username=5"
        })
class LoginThrottleIT {

    private static final String PASSWORD = "simmering-tomatoes-42";

    @LocalServerPort
    private int port;

    @Autowired
    JdbcTemplate jdbc;

    /**
     * The counts live in the shared test database: start from none, and leave none, because a block
     * made here would also hold back other test classes signing in from 127.0.0.1.
     */
    @BeforeEach
    @AfterEach
    void clearThrottleCounts() {
        jdbc.update("DELETE FROM throttle_event");
    }

    @Test
    void sixthAttemptIsRefusedEvenWithTheCorrectPassword() {
        String username = ApiClient.uniqueUsername("Target");
        try (ApiClient owner = new ApiClient(port)) {
            assertThat(owner.register(username, PASSWORD).status()).isEqualTo(201);
        }

        try (ApiClient attacker = new ApiClient(port)) {
            for (int i = 0; i < 5; i++) {
                assertThat(attacker.login(username, "wrong-password-" + i).status())
                        .isEqualTo(401);
            }

            Response blocked = attacker.login(username, PASSWORD);

            assertThat(blocked.status()).isEqualTo(429);
            assertThat(blocked.code()).isEqualTo("LOGIN_THROTTLED");
            long retryAfter = Long.parseLong(blocked.header("Retry-After").orElseThrow());
            assertThat(retryAfter).isPositive().isLessThanOrEqualTo(15 * 60);
            assertThat(blocked.json().path("retryAfterSeconds").asLong()).isEqualTo(retryAfter);
            assertThat(blocked.json().path("detail").asString()).startsWith("Too many attempts.");
            assertThat(attacker.sessionCookie()).isEmpty();
        }
    }

    @Test
    void otherUsernamesFromTheSameClientAreNotBlocked() {
        String target = ApiClient.uniqueUsername("Blocked");
        String other = ApiClient.uniqueUsername("Free");
        try (ApiClient client = new ApiClient(port)) {
            client.register(target, PASSWORD);
            client.logout();
            client.register(other, PASSWORD);
            client.logout();

            for (int i = 0; i < 5; i++) {
                client.login(target, "wrong-password-" + i);
            }

            assertThat(client.login(other, PASSWORD).status()).isEqualTo(200);
        }
    }
}
