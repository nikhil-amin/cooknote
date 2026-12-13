package com.nikhilamin.cooknote.account;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.MissingNode;

/**
 * Plain-HTTP API client for integration tests that behaves like the SPA: it keeps its own cookies
 * (a {@code CookieManager} would drop cookies marked Secure on http) and sends the CSRF token from
 * the XSRF-TOKEN cookie in X-XSRF-TOKEN on every state-changing request.
 */
public final class ApiClient implements AutoCloseable {

    public static final String SESSION_COOKIE = "COOKNOTE_SESSION";
    public static final String CSRF_COOKIE = "XSRF-TOKEN";
    public static final String CSRF_HEADER = "X-XSRF-TOKEN";

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final String baseUrl;
    private final HttpClient http = HttpClient.newHttpClient();
    private final Map<String, String> cookies = new LinkedHashMap<>();

    public ApiClient(int port) {
        this.baseUrl = "http://localhost:" + port;
    }

    /** {@code http://localhost:<port>}, for helpers that send requests of their own. */
    public String baseUrl() {
        return baseUrl;
    }

    /** A username unique to this test run, so tests sharing the database never collide. */
    public static String uniqueUsername(String prefix) {
        return prefix + "_"
                + java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }

    // --- Account helpers -------------------------------------------------------------------

    public Response register(String username, String password) {
        return post(
                "/api/v1/accounts",
                Map.of("username", username, "password", password, "passwordConfirmation", password));
    }

    public Response login(String username, String password) {
        return post("/api/v1/session", Map.of("username", username, "password", password));
    }

    public Response logout() {
        return delete("/api/v1/session");
    }

    // --- Requests ---------------------------------------------------------------------------

    public Response get(String path) {
        return send("GET", path, null, Csrf.NONE, null);
    }

    public Response post(String path, Object body) {
        return send("POST", path, body, Csrf.FROM_COOKIE, null);
    }

    public Response put(String path, Object body) {
        return send("PUT", path, body, Csrf.FROM_COOKIE, null);
    }

    public Response delete(String path) {
        return send("DELETE", path, null, Csrf.FROM_COOKIE, null);
    }

    /** Sends without the X-XSRF-TOKEN header. */
    public Response sendWithoutCsrf(String method, String path, Object body) {
        return send(method, path, body, Csrf.NONE, null);
    }

    /** Sends with an explicit (e.g. wrong) X-XSRF-TOKEN header value. */
    public Response sendWithCsrf(String method, String path, Object body, String token) {
        return send(method, path, body, Csrf.EXPLICIT, token);
    }

    // --- Cookies ----------------------------------------------------------------------------

    public Optional<String> sessionCookie() {
        return Optional.ofNullable(cookies.get(SESSION_COOKIE));
    }

    /** The Spring Session ID behind the cookie (the cookie value is Base64-encoded). */
    public Optional<String> sessionId() {
        return sessionCookie().map(value -> new String(Base64.getDecoder().decode(value), StandardCharsets.UTF_8));
    }

    public Optional<String> csrfToken() {
        return Optional.ofNullable(cookies.get(CSRF_COOKIE));
    }

    /** Uses another client's session cookie (e.g. a cookie kept from before an event). */
    public void setSessionCookie(String value) {
        cookies.put(SESSION_COOKIE, value);
    }

    // --- Internals --------------------------------------------------------------------------

    private enum Csrf {
        NONE,
        FROM_COOKIE,
        EXPLICIT
    }

    private Response send(String method, String path, Object body, Csrf csrf, String explicitToken) {
        if (csrf == Csrf.FROM_COOKIE && !cookies.containsKey(CSRF_COOKIE)) {
            get("/api/v1/session");
        }
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(baseUrl + path))
                .header("Accept", "application/json, application/problem+json");
        if (!cookies.isEmpty()) {
            request.header(
                    "Cookie",
                    cookies.entrySet().stream()
                            .map(entry -> entry.getKey() + "=" + entry.getValue())
                            .collect(Collectors.joining("; ")));
        }
        if (csrf == Csrf.FROM_COOKIE) {
            request.header(CSRF_HEADER, cookies.get(CSRF_COOKIE));
        } else if (csrf == Csrf.EXPLICIT) {
            request.header(CSRF_HEADER, explicitToken);
        }
        if (body != null) {
            request.header("Content-Type", "application/json");
            request.method(method, HttpRequest.BodyPublishers.ofString(toJson(body)));
        } else {
            request.method(method, HttpRequest.BodyPublishers.noBody());
        }

        try {
            HttpResponse<String> response = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
            storeCookies(response.headers());
            return new Response(response.statusCode(), response.headers(), response.body());
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(ex);
        }
    }

    private void storeCookies(HttpHeaders headers) {
        for (String header : headers.allValues("Set-Cookie")) {
            String[] parts = header.split(";");
            String[] nameValue = parts[0].split("=", 2);
            String name = nameValue[0].trim();
            String value = nameValue.length > 1 ? nameValue[1].trim() : "";
            boolean expired = value.isEmpty();
            for (int i = 1; i < parts.length; i++) {
                String attribute = parts[i].trim().toLowerCase(Locale.ROOT);
                if (attribute.equals("max-age=0")) {
                    expired = true;
                }
            }
            if (expired) {
                cookies.remove(name);
            } else {
                cookies.put(name, value);
            }
        }
    }

    private static String toJson(Object body) {
        return body instanceof String text ? text : JSON.writeValueAsString(body);
    }

    @Override
    public void close() {
        http.close();
    }

    /** A response with the body as text and parsed JSON. */
    public record Response(int status, HttpHeaders headers, String body) {

        public JsonNode json() {
            return body == null || body.isEmpty() ? MissingNode.getInstance() : JSON.readTree(body);
        }

        public String code() {
            return json().path("code").asString();
        }

        public Optional<String> header(String name) {
            return headers.firstValue(name);
        }

        public java.util.List<String> setCookies() {
            return headers.allValues("Set-Cookie");
        }
    }
}
