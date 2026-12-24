package com.nikhilamin.cooknote.account;

import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

/**
 * Production runs behind Caddy and nginx with {@code server.forward-headers-strategy=native}. These
 * tests check that the client address and scheme then come from the forwarding headers, but only
 * when the request arrives through a private-address proxy (the Docker network).
 *
 * <p>The test requests come from 127.0.0.1, which Tomcat's default internal-proxy pattern trusts.
 * The nested class changes the pattern so 127.0.0.1 is not a trusted proxy, which stands in for a
 * request that arrives straight from a public address.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestcontainer.class)
@TestPropertySource(
        properties = {
            "server.forward-headers-strategy=native",
            "cooknote.login-throttle.max-failures-per-client=3",
            "cooknote.login-throttle.max-failures-per-username=1000"
        })
class ForwardedClientAddressIT {

    private static final HttpClient HTTP = HttpClient.newHttpClient();

    @LocalServerPort
    int port;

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
    void failuresFromDifferentForwardedClientsAreCountedSeparately() throws Exception {
        for (int i = 0; i < 3; i++) {
            assertThat(failedLogin("198.51.100.1", "Nobody_" + i).statusCode()).isEqualTo(401);
        }

        // The first client is blocked; the second one, through the same proxy, is not.
        assertThat(failedLogin("198.51.100.1", "Nobody_x").statusCode()).isEqualTo(429);
        assertThat(failedLogin("198.51.100.2", "Nobody_y").statusCode()).isEqualTo(401);
    }

    @Test
    void theSchemeFollowsXForwardedProto() throws Exception {
        assertThat(csrfCookie(List.of("X-Forwarded-Proto", "https"))).containsIgnoringCase("Secure");
        assertThat(csrfCookie(List.of())).doesNotContainIgnoringCase("Secure");
    }

    @Nested
    @TestPropertySource(properties = "server.tomcat.remoteip.internal-proxies=203\\.0\\.113\\.\\d{1,3}")
    class FromAnUntrustedAddress {

        @Test
        void aForwardedHeaderIsIgnored() throws Exception {
            // Both "clients" are really 127.0.0.1, so they share one failure count.
            for (int i = 0; i < 3; i++) {
                assertThat(failedLogin("198.51.100." + (i + 10), "Nobody_" + i).statusCode())
                        .isEqualTo(401);
            }

            assertThat(failedLogin("198.51.100.99", "Nobody_z").statusCode()).isEqualTo(429);
        }

        @Test
        void aForwardedProtoIsIgnored() throws Exception {
            assertThat(csrfCookie(List.of("X-Forwarded-Proto", "https"))).doesNotContainIgnoringCase("Secure");
        }
    }

    HttpResponse<String> failedLogin(String forwardedFor, String username) throws IOException, InterruptedException {
        // The CSRF check runs first, so fetch a token the way the SPA does.
        HttpResponse<String> session = send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/session"))
                        .GET(),
                List.of());
        String token = session.headers().allValues("Set-Cookie").stream()
                .filter(cookie -> cookie.startsWith("XSRF-TOKEN="))
                .map(cookie -> cookie.substring("XSRF-TOKEN=".length(), cookie.indexOf(';')))
                .findFirst()
                .orElseThrow();
        HttpRequest.Builder login = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/session"))
                .header("Content-Type", "application/json")
                .header("X-XSRF-TOKEN", token)
                .header("Cookie", "XSRF-TOKEN=" + token)
                .header("X-Forwarded-For", forwardedFor)
                .POST(HttpRequest.BodyPublishers.ofString(
                        "{\"username\":\"" + username + "\",\"password\":\"wrong-password-1\"}"));
        return send(login, List.of());
    }

    /** The XSRF-TOKEN Set-Cookie line of a session request sent with the given extra headers. */
    String csrfCookie(List<String> extraHeaders) throws IOException, InterruptedException {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/session"))
                .GET();
        HttpResponse<String> response = send(request, extraHeaders);
        return response.headers().allValues("Set-Cookie").stream()
                .filter(cookie -> cookie.startsWith("XSRF-TOKEN="))
                .findFirst()
                .orElseThrow();
    }

    private static HttpResponse<String> send(HttpRequest.Builder request, List<String> extraHeaders)
            throws IOException, InterruptedException {
        for (int i = 0; i < extraHeaders.size(); i += 2) {
            request.header(extraHeaders.get(i), extraHeaders.get(i + 1));
        }
        return HTTP.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
}
