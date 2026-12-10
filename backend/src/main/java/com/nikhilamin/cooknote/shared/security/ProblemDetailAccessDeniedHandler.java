package com.nikhilamin.cooknote.shared.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.stereotype.Component;

/**
 * 403 as problem JSON. A missing or wrong CSRF token gives {@code CSRF_TOKEN_INVALID} (research
 * R11); the request is refused before it reaches a controller, so nothing changes.
 */
@Component
public class ProblemDetailAccessDeniedHandler implements AccessDeniedHandler {

    static final String CSRF_CODE = "CSRF_TOKEN_INVALID";
    static final String CSRF_DETAIL = "Your request could not be verified. Please try again.";
    static final String DENIED_CODE = "ACCESS_DENIED";
    static final String DENIED_DETAIL = "You do not have access to this resource.";

    private final ProblemResponseWriter writer;

    public ProblemDetailAccessDeniedHandler(ProblemResponseWriter writer) {
        this.writer = writer;
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException ex)
            throws IOException {
        if (ex instanceof CsrfException) {
            writer.write(request, response, HttpStatus.FORBIDDEN, CSRF_CODE, CSRF_DETAIL);
        } else {
            writer.write(request, response, HttpStatus.FORBIDDEN, DENIED_CODE, DENIED_DETAIL);
        }
    }
}
