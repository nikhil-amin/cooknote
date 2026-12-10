package com.nikhilamin.cooknote.account;

import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.CookNoteApplication;
import com.nikhilamin.cooknote.MutableTestClock;
import com.nikhilamin.cooknote.MutableTestClock.MutableClock;
import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.PostgresTestcontainer.ConnectionDetails;
import java.time.Duration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

/** FR-019 (idle and absolute timeouts), FR-021 (sessions survive a restart), SC-004. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({PostgresTestcontainer.class, MutableTestClock.class})
class SessionLifecycleIT {

    private static final String PASSWORD = "simmering-tomatoes-42";

    @LocalServerPort
    private int port;

    @Autowired
    private MutableClock clock;

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    @Test
    void sessionEndsAtTheAbsoluteTimeoutEvenWhenActive() {
        try (ApiClient client = new ApiClient(port)) {
            client.register(ApiClient.uniqueUsername("Absolute"), PASSWORD);

            clock.advance(Duration.ofDays(13).plusHours(23));
            assertThat(client.get("/api/v1/account").status()).isEqualTo(200);

            clock.advance(Duration.ofHours(1).plusMinutes(1));
            assertThat(client.get("/api/v1/account").status()).isEqualTo(401);
            assertThat(client.get("/api/v1/session")
                            .json()
                            .path("authenticated")
                            .asBoolean())
                    .isFalse();
        }
    }

    @Test
    void sessionSurvivesARestartAndALoggedOutSessionStaysRefused() {
        ConnectionDetails db = PostgresTestcontainer.connectionDetails();
        String kept;
        String loggedOut;

        try (ConfigurableApplicationContext first = startApplication(db)) {
            int firstPort = localPort(first);
            try (ApiClient keeper = new ApiClient(firstPort);
                    ApiClient leaver = new ApiClient(firstPort)) {
                keeper.register(ApiClient.uniqueUsername("Keeper"), PASSWORD);
                leaver.register(ApiClient.uniqueUsername("Leaver"), PASSWORD);
                kept = keeper.sessionCookie().orElseThrow();
                loggedOut = leaver.sessionCookie().orElseThrow();
                assertThat(leaver.logout().status()).isEqualTo(204);
            }
        }

        try (ConfigurableApplicationContext second = startApplication(db)) {
            int secondPort = localPort(second);
            try (ApiClient keeper = new ApiClient(secondPort);
                    ApiClient leaver = new ApiClient(secondPort)) {
                keeper.setSessionCookie(kept);
                leaver.setSessionCookie(loggedOut);

                assertThat(keeper.get("/api/v1/account").status()).isEqualTo(200);
                assertThat(leaver.get("/api/v1/account").status()).isEqualTo(401);
            }
        }
    }

    private static ConfigurableApplicationContext startApplication(ConnectionDetails db) {
        return new SpringApplicationBuilder(CookNoteApplication.class)
                .profiles("test")
                // Command-line arguments outrank application.yaml (default properties would not).
                .run(
                        "--server.port=0",
                        "--spring.datasource.url=" + db.jdbcUrl(),
                        "--spring.datasource.username=" + db.username(),
                        "--spring.datasource.password=" + db.password());
    }

    private static int localPort(ConfigurableApplicationContext context) {
        return Integer.parseInt(context.getEnvironment().getRequiredProperty("local.server.port"));
    }

    @Nested
    @TestPropertySource(properties = "server.servlet.session.timeout=2s")
    class IdleTimeout {

        @LocalServerPort
        private int idlePort;

        @Test
        void sessionEndsAfterTheIdleTimeout() throws InterruptedException {
            try (ApiClient client = new ApiClient(idlePort)) {
                client.register(ApiClient.uniqueUsername("Idle"), PASSWORD);
                assertThat(client.get("/api/v1/account").status()).isEqualTo(200);

                Thread.sleep(Duration.ofMillis(3_000));

                assertThat(client.get("/api/v1/account").status()).isEqualTo(401);
            }
        }
    }
}
