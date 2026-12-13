package com.nikhilamin.cooknote.admin;

import com.nikhilamin.cooknote.shared.web.ApiProblemException;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;

/**
 * Errors of the admin area (contracts/admin-api.md). A submission that is missing or in the wrong
 * state is answered with the submission capability's codes.
 */
public final class AdminErrors {

    private AdminErrors() {}

    /** 429: this administrator has used the retries allowed per minute (FR-016), with Retry-After. */
    public static final class AdminRetryThrottledException extends ApiProblemException {
        private final long retryAfterSeconds;

        public AdminRetryThrottledException(long retryAfterSeconds) {
            super(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "ADMIN_RETRY_THROTTLED",
                    "Too many retries. Try again in " + retryAfterSeconds
                            + (retryAfterSeconds == 1 ? " second." : " seconds."));
            this.retryAfterSeconds = retryAfterSeconds;
        }

        @Override
        public Map<String, Object> properties() {
            return Map.of("retryAfterSeconds", retryAfterSeconds);
        }

        @Override
        public HttpHeaders headers() {
            HttpHeaders headers = new HttpHeaders();
            headers.set(HttpHeaders.RETRY_AFTER, Long.toString(retryAfterSeconds));
            return headers;
        }
    }
}
