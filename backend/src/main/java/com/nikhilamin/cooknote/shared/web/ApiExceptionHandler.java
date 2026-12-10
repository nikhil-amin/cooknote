package com.nikhilamin.cooknote.shared.web;

import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * Maps every API error to RFC 9457 problem details (contracts/error-format.md).
 *
 * <p>Framework errors (404, 405, 400, 415, …) are converted by {@link ResponseEntityExceptionHandler}.
 * Anything else becomes a generic 500 whose only link to the real cause is a correlation ID, also
 * written to the server log with the stack trace.
 */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    static final String NOT_FOUND_DETAIL = "No resource exists at this path.";
    static final String INTERNAL_ERROR_DETAIL = "An unexpected error occurred. Please try again later.";
    static final String CORRELATION_ID = "correlationId";
    static final URI ABOUT_BLANK = URI.create("about:blank");

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(Exception.class)
    ResponseEntity<Object> handleUnexpected(Exception ex, WebRequest request) {
        String correlationId = UUID.randomUUID().toString();
        log.error("Unexpected error [correlationId={}]", correlationId, ex);

        ProblemDetail body = ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, INTERNAL_ERROR_DETAIL);
        body.setProperty(CORRELATION_ID, correlationId);
        return createResponseEntity(body, new HttpHeaders(), HttpStatus.INTERNAL_SERVER_ERROR, request);
    }

    @Override
    protected ResponseEntity<Object> handleNoResourceFoundException(
            NoResourceFoundException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        ex.getBody().setDetail(NOT_FOUND_DETAIL);
        return super.handleNoResourceFoundException(ex, headers, status, request);
    }

    @Override
    protected ResponseEntity<Object> createResponseEntity(
            Object body, HttpHeaders headers, HttpStatusCode statusCode, WebRequest request) {
        if (body instanceof ProblemDetail problem) {
            // The contract requires "type" on every error; Spring omits it when it is the default.
            if (problem.getType() == null || ABOUT_BLANK.equals(problem.getType())) {
                problem.setType(ABOUT_BLANK);
            }
            if (problem.getInstance() == null) {
                HttpServletRequest servletRequest =
                        ((NativeWebRequest) request).getNativeRequest(HttpServletRequest.class);
                if (servletRequest != null) {
                    problem.setInstance(URI.create(servletRequest.getRequestURI()));
                }
            }
        }
        return super.createResponseEntity(body, headers, statusCode, request);
    }
}
