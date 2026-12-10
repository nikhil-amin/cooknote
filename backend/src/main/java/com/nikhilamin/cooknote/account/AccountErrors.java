package com.nikhilamin.cooknote.account;

import com.nikhilamin.cooknote.shared.web.ApiProblemException;
import com.nikhilamin.cooknote.shared.web.FieldError;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;

/**
 * Account errors and their API codes (contracts/accounts-api.md). Each is rendered as RFC 9457
 * problem details by the shared {@code ApiExceptionHandler}. Details never contain user input.
 */
public final class AccountErrors {

    private AccountErrors() {}

    /** 400 VALIDATION_FAILED with every field problem listed. */
    public static final class ValidationFailedException extends ApiProblemException {
        private final List<FieldError> errors;

        public ValidationFailedException(List<FieldError> errors) {
            super(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Some fields need attention.");
            this.errors = List.copyOf(errors);
        }

        public List<FieldError> errors() {
            return errors;
        }

        @Override
        public Map<String, Object> properties() {
            return Map.of("errors", errors);
        }
    }

    /** 409: taken in any case, or reserved. Both look the same to the user (spec US1). */
    public static final class UsernameUnavailableException extends ApiProblemException {
        public UsernameUnavailableException() {
            super(HttpStatus.CONFLICT, "USERNAME_UNAVAILABLE", "This username is not available.");
        }

        @Override
        public Map<String, Object> properties() {
            return Map.of("field", "username");
        }
    }

    /** 400: re-entered password is wrong on password change or account deletion. */
    public static final class CurrentPasswordIncorrectException extends ApiProblemException {
        public CurrentPasswordIncorrectException() {
            super(HttpStatus.BAD_REQUEST, "CURRENT_PASSWORD_INCORRECT", "The password you entered is incorrect.");
        }
    }

    /** 401: wrong password or unknown username, indistinguishable (FR-015). */
    public static final class InvalidCredentialsException extends ApiProblemException {
        public InvalidCredentialsException() {
            super(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "The username or password is incorrect.");
        }
    }

    /** 429: login throttled (FR-014), with Retry-After. */
    public static final class LoginThrottledException extends ApiProblemException {
        private final long retryAfterSeconds;

        public LoginThrottledException(long retryAfterSeconds) {
            super(HttpStatus.TOO_MANY_REQUESTS, "LOGIN_THROTTLED", waitMessage(retryAfterSeconds));
            this.retryAfterSeconds = retryAfterSeconds;
        }

        public long retryAfterSeconds() {
            return retryAfterSeconds;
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

        private static String waitMessage(long seconds) {
            long minutes = Math.max(1, (seconds + 59) / 60);
            return "Too many attempts. Try again in " + minutes + (minutes == 1 ? " minute." : " minutes.");
        }
    }

    /** 401: the session's account no longer exists (same code as the security entry point). */
    public static final class NotAuthenticatedException extends ApiProblemException {
        public NotAuthenticatedException() {
            super(HttpStatus.UNAUTHORIZED, "NOT_AUTHENTICATED", "You need to log in to continue.");
        }
    }

    /** 403: registration attempted while signed in. */
    public static final class AlreadyAuthenticatedException extends ApiProblemException {
        public AlreadyAuthenticatedException() {
            super(HttpStatus.FORBIDDEN, "ALREADY_AUTHENTICATED", "You are already signed in.");
        }
    }

    /** 409: the account row changed in parallel (version column); the user can retry. */
    public static final class AccountChangedConcurrentlyException extends ApiProblemException {
        public AccountChangedConcurrentlyException() {
            super(
                    HttpStatus.CONFLICT,
                    "ACCOUNT_CHANGED_CONCURRENTLY",
                    "Your account was changed elsewhere. Please try again.");
        }
    }
}
