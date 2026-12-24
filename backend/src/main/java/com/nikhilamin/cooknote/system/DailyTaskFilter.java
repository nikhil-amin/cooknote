package com.nikhilamin.cooknote.system;

import com.nikhilamin.cooknote.shared.web.EdgeRequestFilter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Answers {@code POST /internal/daily}, which the Lambda Web Adapter sends when the nightly
 * EventBridge schedule invokes the function (its pass-through path holds the secret, so
 * {@link EdgeRequestFilter} lets it in). Amplify forwards only {@code /api/*}, and a request that came
 * through it carries {@code CloudFront-Viewer-Address}, so visitors can't start it. Handled here,
 * before Spring Security, because it has no session or CSRF token. 200 when every step worked, 500
 * otherwise; the body lists the steps.
 */
public class DailyTaskFilter extends OncePerRequestFilter {

    public static final String PATH = "/internal/daily";

    private final DailyTasks tasks;

    public DailyTaskFilter(DailyTasks tasks) {
        this.tasks = tasks;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !PATH.equals(request.getRequestURI());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (!"POST".equals(request.getMethod()) || request.getHeader(EdgeRequestFilter.VIEWER_ADDRESS) != null) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            response.setContentLength(0);
            return;
        }
        Map<String, String> result = tasks.runAll();
        boolean ok = result.values().stream().allMatch("ok"::equals);
        String body = result.entrySet().stream()
                .map(e -> "\"" + e.getKey() + "\":\"" + e.getValue() + "\"")
                .collect(Collectors.joining(",", "{", "}"));
        response.setStatus(ok ? HttpServletResponse.SC_OK : HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        response.setContentType("application/json");
        response.getOutputStream().write(body.getBytes(StandardCharsets.UTF_8));
    }
}
