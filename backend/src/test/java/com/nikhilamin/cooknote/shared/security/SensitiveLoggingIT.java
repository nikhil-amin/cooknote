package com.nikhilamin.cooknote.shared.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

/**
 * Runs every account action with known unique values and checks that no secret reaches the log,
 * while the security events do (FR-027, SC-007).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestcontainer.class)
@ExtendWith(OutputCaptureExtension.class)
class SensitiveLoggingIT {

    @LocalServerPort
    private int port;

    @Test
    void secretsNeverReachTheLog(CapturedOutput output) {
        String marker = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String password = "first-secret-" + marker;
        String newPassword = "second-secret-" + marker;
        String wrongPassword = "wrong-secret-" + marker;
        String typedInFailedLogin = "Nobody_" + marker;
        String username = ApiClient.uniqueUsername("Logged");
        String renamed = ApiClient.uniqueUsername("Renamed");
        Set<String> secrets = new LinkedHashSet<>(Set.of(password, newPassword, wrongPassword, typedInFailedLogin));

        try (ApiClient client = new ApiClient(port)) {
            assertThat(client.register(username, password).status()).isEqualTo(201);
            collectTokens(client, secrets);
            assertThat(client.logout().status()).isEqualTo(204);

            assertThat(client.login(typedInFailedLogin, wrongPassword).status()).isEqualTo(401);
            assertThat(client.login(username, wrongPassword).status()).isEqualTo(401);
            assertThat(client.login(username, password).status()).isEqualTo(200);
            collectTokens(client, secrets);

            assertThat(client.put("/api/v1/account/username", Map.of("username", renamed))
                            .status())
                    .isEqualTo(200);
            assertThat(client.put(
                                    "/api/v1/account/password",
                                    Map.of(
                                            "currentPassword",
                                            password,
                                            "newPassword",
                                            newPassword,
                                            "newPasswordConfirmation",
                                            newPassword))
                            .status())
                    .isEqualTo(204);
            collectTokens(client, secrets);

            assertThat(client.post("/api/v1/account/deletion", Map.of("password", wrongPassword))
                            .status())
                    .isEqualTo(400);
            assertThat(client.post("/api/v1/account/deletion", Map.of("password", newPassword))
                            .status())
                    .isEqualTo(204);
        }

        String log = output.getAll();
        for (String secret : secrets) {
            assertThat(log).as("log must not contain a secret").doesNotContain(secret);
        }
        assertThat(log)
                .contains("cooknote.security")
                .contains("event=REGISTER outcome=SUCCESS")
                .contains("event=LOGIN outcome=FAILURE")
                .contains("event=LOGIN outcome=SUCCESS")
                .contains("event=USERNAME_CHANGE outcome=SUCCESS")
                .contains("event=PASSWORD_CHANGE outcome=SUCCESS")
                .contains("event=ACCOUNT_DELETE outcome=REJECTED")
                .contains("event=ACCOUNT_DELETE outcome=SUCCESS");
    }

    private static void collectTokens(ApiClient client, Set<String> secrets) {
        client.get("/api/v1/session");
        client.sessionCookie().ifPresent(secrets::add);
        client.sessionId().ifPresent(secrets::add);
        client.csrfToken().ifPresent(secrets::add);
    }
}
