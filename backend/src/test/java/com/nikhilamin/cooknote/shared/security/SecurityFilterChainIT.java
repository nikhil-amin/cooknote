package com.nikhilamin.cooknote.shared.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

/** Public vs protected endpoints and problem-JSON 401/403 (research R10, R11, R14). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestcontainer.class)
class SecurityFilterChainIT {

    @LocalServerPort
    private int port;

    @Test
    void statusIsPublic() {
        try (ApiClient client = new ApiClient(port)) {
            assertThat(client.get("/api/v1/status").status()).isEqualTo(200);
        }
    }

    @Test
    void sessionIsPublicIssuesTheCsrfCookieAndReportsSignedOut() {
        try (ApiClient client = new ApiClient(port)) {
            Response response = client.get("/api/v1/session");

            assertThat(response.status()).isEqualTo(200);
            assertThat(response.json().path("authenticated").asBoolean()).isFalse();
            assertThat(response.json().has("account")).isFalse();
            assertThat(response.header("Cache-Control"))
                    .hasValueSatisfying(v -> assertThat(v).contains("no-store"));
            assertThat(response.setCookies())
                    .anySatisfy(cookie ->
                            assertThat(cookie).startsWith("XSRF-TOKEN=").doesNotContainIgnoringCase("HttpOnly"));
            assertThat(client.csrfToken()).isPresent();
            // Anonymous requests do not create server-side sessions.
            assertThat(client.sessionCookie()).isEmpty();
        }
    }

    @Test
    void protectedEndpointWithoutSessionIs401ProblemJson() {
        try (ApiClient client = new ApiClient(port)) {
            Response response = client.get("/api/v1/account");

            assertThat(response.status()).isEqualTo(401);
            assertThat(response.header("Content-Type"))
                    .hasValueSatisfying(v -> assertThat(v).startsWith("application/problem+json"));
            assertThat(response.json().path("type").asString()).isEqualTo("about:blank");
            assertThat(response.json().path("title").asString()).isEqualTo("Unauthorized");
            assertThat(response.json().path("status").asInt()).isEqualTo(401);
            assertThat(response.json().path("detail").asString()).isNotBlank();
            assertThat(response.json().path("instance").asString()).isEqualTo("/api/v1/account");
            assertThat(response.code()).isEqualTo("NOT_AUTHENTICATED");
            assertThat(client.sessionCookie()).isEmpty();
        }
    }

    @Test
    void stateChangingRequestWithoutCsrfTokenIs403ProblemJson() {
        try (ApiClient client = new ApiClient(port)) {
            client.get("/api/v1/session");
            Response response = client.sendWithoutCsrf(
                    "POST", "/api/v1/session", Map.of("username", "cook_book", "password", "irrelevant-1"));

            assertThat(response.status()).isEqualTo(403);
            assertThat(response.header("Content-Type"))
                    .hasValueSatisfying(v -> assertThat(v).startsWith("application/problem+json"));
            assertThat(response.json().path("title").asString()).isEqualTo("Forbidden");
            assertThat(response.json().path("instance").asString()).isEqualTo("/api/v1/session");
            assertThat(response.code()).isEqualTo("CSRF_TOKEN_INVALID");
        }
    }

    /** 008 research R10: photo images are open; the service decides who sees what. */
    @Test
    void photoImagesAreOpenButPhotoChangesNeedASession() {
        try (ApiClient client = new ApiClient(port)) {
            Response image = client.get("/api/v1/photos/" + java.util.UUID.randomUUID() + "/display");
            assertThat(image.status()).isEqualTo(404);
            assertThat(image.code()).isEqualTo("PHOTO_NOT_FOUND");
            assertThat(client.sessionCookie()).isEmpty();

            Response remove = client.delete("/api/v1/recipes/" + java.util.UUID.randomUUID() + "/photo");
            assertThat(remove.status()).isEqualTo(401);
            assertThat(remove.code()).isEqualTo("NOT_AUTHENTICATED");
        }
    }

    /** 009 research R2: the admin rule comes after the open rules and before the user default. */
    @Test
    void adminPathsNeedASessionAndPublicPathsStayOpen() {
        try (ApiClient client = new ApiClient(port)) {
            assertThat(client.get("/api/v1/admin/dashboard").status()).isEqualTo(401);
            assertThat(client.post("/api/v1/admin/submissions/" + java.util.UUID.randomUUID() + "/retry", null)
                            .code())
                    .isEqualTo("NOT_AUTHENTICATED");
            assertThat(client.get("/api/v1/public/recipes").status()).isEqualTo(200);
        }
    }

    @Test
    void apiDocsArePublic() {
        try (ApiClient client = new ApiClient(port)) {
            assertThat(client.get("/v3/api-docs").status()).isEqualTo(200);
        }
    }
}
