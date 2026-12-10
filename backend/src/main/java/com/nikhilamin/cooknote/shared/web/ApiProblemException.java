package com.nikhilamin.cooknote.shared.web;

import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;

/**
 * An expected API error with a stable {@code code}. {@link ApiExceptionHandler} turns it into
 * RFC 9457 problem details using the status, code, detail and extra members declared here, so
 * capabilities define their errors without the shared layer knowing about them.
 */
public abstract class ApiProblemException extends RuntimeException {

    private final HttpStatus status;
    private final String code;
    private final String detail;

    protected ApiProblemException(HttpStatus status, String code, String detail) {
        // The message is the code only: details never carry user input, and no stack trace is needed.
        super(code, null, false, false);
        this.status = status;
        this.code = code;
        this.detail = detail;
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }

    public String detail() {
        return detail;
    }

    /** Extra problem members besides {@code code}. */
    public Map<String, Object> properties() {
        return Map.of();
    }

    /** Extra response headers. */
    public HttpHeaders headers() {
        return new HttpHeaders();
    }
}
