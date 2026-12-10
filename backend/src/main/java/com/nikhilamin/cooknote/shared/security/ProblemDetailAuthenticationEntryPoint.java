package com.nikhilamin.cooknote.shared.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

/** 401 NOT_AUTHENTICATED as problem JSON for a protected endpoint without a valid session. */
@Component
public class ProblemDetailAuthenticationEntryPoint implements AuthenticationEntryPoint {

    static final String CODE = "NOT_AUTHENTICATED";
    static final String DETAIL = "You need to log in to continue.";

    private final ProblemResponseWriter writer;

    public ProblemDetailAuthenticationEntryPoint(ProblemResponseWriter writer) {
        this.writer = writer;
    }

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response, AuthenticationException ex)
            throws IOException {
        writer.write(request, response, HttpStatus.UNAUTHORIZED, CODE, DETAIL);
    }
}
