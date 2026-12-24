package com.nikhilamin.cooknote.shared.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.servlet.http.HttpServletRequest;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** What the Lambda edge filter lets through, and how the request looks afterwards. */
class EdgeRequestFilterTest {

    private static final String SECRET = "s3cr3t-path-part-0123456789";

    private final EdgeRequestFilter filter = new EdgeRequestFilter(SECRET);

    @Test
    void aRequestWithoutTheSecretIsRefused() throws Exception {
        assertThat(run(request("/api/v1/status")).status).isEqualTo(403);
        assertThat(run(request("/")).status).isEqualTo(403);
        assertThat(run(request("/" + SECRET)).status).isEqualTo(403);
    }

    @Test
    void aWrongSecretIsRefused() throws Exception {
        assertThat(run(request("/wrong-secret-part-0123456789/api/v1/status")).status)
                .isEqualTo(403);
        assertThat(run(request("/" + SECRET + "x/api/v1/status")).status).isEqualTo(403);
        assertThat(run(request("/" + SECRET.substring(1) + "/api/v1/status")).status)
                .isEqualTo(403);
    }

    @Test
    void theSecretIsTakenOffThePath() throws Exception {
        Result result = run(request("/" + SECRET + "/api/v1/recipes/abc"));

        assertThat(result.status).isEqualTo(200);
        assertThat(result.seen.getRequestURI()).isEqualTo("/api/v1/recipes/abc");
        assertThat(result.seen.getServletPath()).isEqualTo("/api/v1/recipes/abc");
        assertThat(result.seen.getRequestURL().toString()).doesNotContain(SECRET);
    }

    @Test
    void theRequestCountsAsHttpsOnTheSiteAddress() throws Exception {
        MockHttpServletRequest request = request("/" + SECRET + "/api/v1/session");
        request.addHeader("X-Forwarded-Host", "cooknote.example.com");

        HttpServletRequest seen = run(request).seen;

        assertThat(seen.isSecure()).isTrue();
        assertThat(seen.getScheme()).isEqualTo("https");
        assertThat(seen.getRequestURL().toString()).isEqualTo("https://cooknote.example.com/api/v1/session");
    }

    @Test
    void theVisitorsAddressComesFromCloudFrontAndForwardedForIsIgnored() throws Exception {
        MockHttpServletRequest request = request("/" + SECRET + "/api/v1/session");
        request.addHeader("X-Forwarded-For", "203.0.113.66");
        request.addHeader(EdgeRequestFilter.VIEWER_ADDRESS, "198.51.100.10:46532");

        assertThat(run(request).seen.getRemoteAddr()).isEqualTo("198.51.100.10");
    }

    @Test
    void ipv6AddressesLoseOnlyThePort() {
        assertThat(address("2001:db8::1:46532")).isEqualTo("2001:db8::1");
        assertThat(address("[2001:db8::1]:46532")).isEqualTo("2001:db8::1");
    }

    @Test
    void aMissingOrMalformedAddressIsUnknown() {
        assertThat(address(null)).isEqualTo(EdgeRequestFilter.UNKNOWN_CLIENT);
        assertThat(address("no-port")).isEqualTo(EdgeRequestFilter.UNKNOWN_CLIENT);
        assertThat(address("<script>:80")).isEqualTo(EdgeRequestFilter.UNKNOWN_CLIENT);
        assertThat(address(":80")).isEqualTo(EdgeRequestFilter.UNKNOWN_CLIENT);
    }

    @Test
    void aShortSecretIsRefusedAtStartUp() {
        assertThatThrownBy(() -> new EdgeRequestFilter("short")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new EdgeRequestFilter("")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new EdgeRequestFilter("has/a-slash-0123456789"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static String address(String header) {
        MockHttpServletRequest request = request("/x");
        if (header != null) {
            request.addHeader(EdgeRequestFilter.VIEWER_ADDRESS, header);
        }
        return EdgeRequestFilter.clientAddress(request);
    }

    private static MockHttpServletRequest request(String uri) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", uri);
        request.setServletPath(uri);
        request.setRemoteAddr("127.0.0.1");
        return request;
    }

    private Result run(MockHttpServletRequest request) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<HttpServletRequest> seen = new AtomicReference<>();
        filter.doFilter(request, response, (req, res) -> seen.set((HttpServletRequest) req));
        return new Result(response.getStatus(), seen.get());
    }

    private record Result(int status, HttpServletRequest seen) {}
}
