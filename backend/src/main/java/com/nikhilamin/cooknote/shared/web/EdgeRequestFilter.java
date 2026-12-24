package com.nikhilamin.cooknote.shared.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.regex.Pattern;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Production on AWS Lambda only (decision 0026): every request must come through Amplify Hosting.
 *
 * <p>The function's own address is public, so Amplify forwards {@code /api/*} to
 * {@code /<secret>/api/*}. This filter refuses (403, empty body) every request whose first path part
 * isn't the secret, compared in constant time, and takes the secret off the path before anything
 * else sees it. The visitor's address comes from {@code CloudFront-Viewer-Address}, which Amplify
 * sets and replaces when a visitor sends a made-up one; {@code X-Forwarded-For} is never read,
 * because Amplify passes a made-up one on unchanged. The request counts as HTTPS, as it was to
 * Amplify. Never log the secret.
 */
public class EdgeRequestFilter extends OncePerRequestFilter {

    public static final String VIEWER_ADDRESS = "CloudFront-Viewer-Address";

    /** Unknown when the header is missing or malformed, so such requests share one sign-in limit. */
    static final String UNKNOWN_CLIENT = "unknown";

    private static final Pattern ADDRESS = Pattern.compile("[0-9A-Fa-f:.]{2,45}");

    private final byte[] secret;

    public EdgeRequestFilter(String secret) {
        if (secret == null || secret.length() < 16 || secret.contains("/")) {
            throw new IllegalArgumentException("COOKNOTE_EDGE_SECRET must be at least 16 characters, without '/'.");
        }
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String uri = request.getRequestURI();
        int end = uri.indexOf('/', 1);
        if (!uri.startsWith("/") || end < 0 || !matches(uri.substring(1, end))) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.setContentLength(0);
            return;
        }
        chain.doFilter(new EdgeRequest(request, uri.substring(end), clientAddress(request)), response);
    }

    private boolean matches(String firstPart) {
        return MessageDigest.isEqual(secret, firstPart.getBytes(StandardCharsets.UTF_8));
    }

    /** "198.51.100.10:46532", "2001:db8::1:46532" or "[2001:db8::1]:46532": the address without its port. */
    static String clientAddress(HttpServletRequest request) {
        String value = request.getHeader(VIEWER_ADDRESS);
        if (value == null) {
            return UNKNOWN_CLIENT;
        }
        value = value.strip();
        int port = value.lastIndexOf(':');
        if (port <= 0) {
            return UNKNOWN_CLIENT;
        }
        String address = value.substring(0, port);
        if (address.startsWith("[") && address.endsWith("]")) {
            address = address.substring(1, address.length() - 1);
        }
        return ADDRESS.matcher(address).matches() ? address : UNKNOWN_CLIENT;
    }

    /** The request as the app should see it: without the secret, from the visitor, over HTTPS. */
    private static final class EdgeRequest extends HttpServletRequestWrapper {

        private final String path;
        private final String client;

        EdgeRequest(HttpServletRequest request, String path, String client) {
            super(request);
            this.path = path;
            this.client = client;
        }

        @Override
        public String getRequestURI() {
            return getContextPath() + path;
        }

        @Override
        public String getServletPath() {
            return path;
        }

        @Override
        public String getPathInfo() {
            return null;
        }

        @Override
        public StringBuffer getRequestURL() {
            return new StringBuffer("https://").append(getServerName()).append(getRequestURI());
        }

        @Override
        public String getRemoteAddr() {
            return client;
        }

        @Override
        public String getRemoteHost() {
            return client;
        }

        @Override
        public boolean isSecure() {
            return true;
        }

        @Override
        public String getScheme() {
            return "https";
        }

        @Override
        public int getServerPort() {
            return 443;
        }

        @Override
        public String getServerName() {
            String host = getHeader("X-Forwarded-Host");
            return host == null || host.isBlank() ? super.getServerName() : host.strip();
        }
    }
}
