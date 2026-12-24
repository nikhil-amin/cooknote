package com.nikhilamin.cooknote.system;

import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.photo.S3MockSupport;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.config.TaskManagementConfigUtils;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;

/**
 * The app as it runs on AWS Lambda ({@code lambda} profile), with PostgreSQL and a local look-alike of
 * S3: only requests under the secret path get in, the visitor's address comes from Amplify's header,
 * no timers run, and the daily task answers the nightly schedule.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestcontainer.class)
@ActiveProfiles({"test", "lambda"})
@TestPropertySource(
        properties = {
            "COOKNOTE_EDGE_SECRET=" + LambdaProfileIT.SECRET,
            "COOKNOTE_DB_HOST=localhost",
            "AWS_REGION=us-east-1",
            "spring.ai.model.chat=none",
            "cooknote.login-throttle.max-failures-per-client=3",
            "cooknote.login-throttle.max-failures-per-username=1000"
        })
class LambdaProfileIT {

    static final String SECRET = "test-edge-secret-0123456789";

    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final String BUCKET = S3MockSupport.newBucket(S3MockSupport.client());

    @DynamicPropertySource
    static void s3(DynamicPropertyRegistry registry) {
        registry.add("COOKNOTE_S3_BUCKET", () -> BUCKET);
        registry.add("cooknote.photos.s3.endpoint", S3MockSupport::endpoint);
    }

    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ApplicationContext context;

    @BeforeEach
    @AfterEach
    void clearThrottleCounts() {
        jdbc.update("DELETE FROM throttle_event");
    }

    @Test
    void onlyRequestsUnderTheSecretPathGetIn() throws Exception {
        assertThat(get("/api/v1/status").statusCode()).isEqualTo(403);
        assertThat(get("/wrong-secret-0123456789/api/v1/status").statusCode()).isEqualTo(403);
        assertThat(get("/" + SECRET + "/api/v1/status").statusCode()).isEqualTo(200);
    }

    @Test
    void theApiDocumentationIsOff() throws Exception {
        assertThat(get("/" + SECRET + "/v3/api-docs").statusCode()).isEqualTo(404);
    }

    @Test
    void noTimersRun() {
        assertThat(context.containsBean(TaskManagementConfigUtils.SCHEDULED_ANNOTATION_PROCESSOR_BEAN_NAME))
                .isFalse();
    }

    @Test
    void signInLimitsFollowTheVisitorsAddressNotForwardedFor() throws Exception {
        for (int i = 0; i < 3; i++) {
            assertThat(failedLogin("198.51.100.1:40000", "203.0.113." + i).statusCode())
                    .isEqualTo(401);
        }

        assertThat(failedLogin("198.51.100.1:40001", "203.0.113.99").statusCode())
                .isEqualTo(429);
        assertThat(failedLogin("198.51.100.2:40000", "198.51.100.1").statusCode())
                .isEqualTo(401);
    }

    @Test
    void theCsrfCookieIsSecure() throws Exception {
        assertThat(csrfCookie()).containsIgnoringCase("Secure");
    }

    @Test
    void theNightlyScheduleRunsTheDailyTask() throws Exception {
        HttpResponse<String> response = send(HttpRequest.newBuilder(uri("/" + SECRET + DailyTaskFilter.PATH))
                .POST(HttpRequest.BodyPublishers.ofString("{\"source\":\"aws.scheduler\"}")));

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).isEqualTo("{\"sessions\":\"ok\",\"photos\":\"ok\",\"throttles\":\"ok\"}");
    }

    @Test
    void visitorsCantStartTheDailyTask() throws Exception {
        assertThat(send(HttpRequest.newBuilder(uri(DailyTaskFilter.PATH)).POST(HttpRequest.BodyPublishers.noBody()))
                        .statusCode())
                .isEqualTo(403);
        assertThat(send(HttpRequest.newBuilder(uri("/" + SECRET + DailyTaskFilter.PATH))
                                .header("CloudFront-Viewer-Address", "198.51.100.1:40000")
                                .POST(HttpRequest.BodyPublishers.noBody()))
                        .statusCode())
                .isEqualTo(404);
        assertThat(get("/" + SECRET + DailyTaskFilter.PATH).statusCode()).isEqualTo(404);
    }

    private HttpResponse<String> failedLogin(String viewerAddress, String forwardedFor)
            throws IOException, InterruptedException {
        String token = xsrfToken(csrfCookie());
        return send(HttpRequest.newBuilder(uri("/" + SECRET + "/api/v1/session"))
                .header("Content-Type", "application/json")
                .header("X-XSRF-TOKEN", token)
                .header("Cookie", "XSRF-TOKEN=" + token)
                .header("CloudFront-Viewer-Address", viewerAddress)
                .header("X-Forwarded-For", forwardedFor)
                .POST(HttpRequest.BodyPublishers.ofString(
                        "{\"username\":\"Nobody_at_all\",\"password\":\"wrong-password-1\"}")));
    }

    private String csrfCookie() throws IOException, InterruptedException {
        return get("/" + SECRET + "/api/v1/session").headers().allValues("Set-Cookie").stream()
                .filter(cookie -> cookie.startsWith("XSRF-TOKEN="))
                .findFirst()
                .orElseThrow();
    }

    private static String xsrfToken(String cookie) {
        return cookie.substring("XSRF-TOKEN=".length(), cookie.indexOf(';'));
    }

    private HttpResponse<String> get(String path) throws IOException, InterruptedException {
        return send(HttpRequest.newBuilder(uri(path)).GET());
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    private static HttpResponse<String> send(HttpRequest.Builder request) throws IOException, InterruptedException {
        return HTTP.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
}
