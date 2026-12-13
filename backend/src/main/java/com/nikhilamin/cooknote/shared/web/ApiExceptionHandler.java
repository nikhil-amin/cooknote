package com.nikhilamin.cooknote.shared.web;

import com.nikhilamin.cooknote.photo.PhotoErrors.PhotoTooLargeException;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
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

    static final String CODE = "code";
    static final String ERRORS = "errors";
    static final String VALIDATION_FAILED = "VALIDATION_FAILED";
    static final String VALIDATION_FAILED_DETAIL = "Some fields need attention.";
    static final String ACCOUNT_CHANGED_CONCURRENTLY = "ACCOUNT_CHANGED_CONCURRENTLY";
    static final String ACCOUNT_CHANGED_CONCURRENTLY_DETAIL = "Your account was changed elsewhere. Please try again.";

    private static final Set<String> REQUIRED_CONSTRAINTS = Set.of("NotNull", "NotBlank", "NotEmpty");

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    /** Expected errors with a stable code (e.g. 409 USERNAME_UNAVAILABLE, 429 LOGIN_THROTTLED). */
    @ExceptionHandler(ApiProblemException.class)
    ResponseEntity<Object> handleApiProblem(ApiProblemException ex, WebRequest request) {
        ProblemDetail body = ProblemDetail.forStatusAndDetail(ex.status(), ex.detail());
        body.setProperty(CODE, ex.code());
        ex.properties().forEach(body::setProperty);
        return createResponseEntity(body, ex.headers(), ex.status(), request);
    }

    /** Concurrent update detected by an entity's version column (Constitution VI). */
    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    ResponseEntity<Object> handleOptimisticLock(ObjectOptimisticLockingFailureException ex, WebRequest request) {
        ProblemDetail body = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ACCOUNT_CHANGED_CONCURRENTLY_DETAIL);
        body.setProperty(CODE, ACCOUNT_CHANGED_CONCURRENTLY);
        return createResponseEntity(body, new HttpHeaders(), HttpStatus.CONFLICT, request);
    }

    /**
     * Bean Validation on request DTOs checks shape only (research R14): a missing or blank field
     * becomes {@code REQUIRED}. Business rules are reported by the capability's policies.
     */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        Map<String, FieldError> byField = new LinkedHashMap<>();
        for (org.springframework.validation.FieldError error :
                ex.getBindingResult().getFieldErrors()) {
            String code = REQUIRED_CONSTRAINTS.contains(error.getCode()) ? FieldError.REQUIRED : "INVALID";
            FieldError problem = FieldError.REQUIRED.equals(code)
                    ? FieldError.required(error.getField())
                    : new FieldError(error.getField(), code, "This value is not valid.");
            byField.putIfAbsent(error.getField(), problem);
        }
        return createResponseEntity(validationFailed(List.copyOf(byField.values())), headers, status, request);
    }

    /** Builds the 400 VALIDATION_FAILED body with every field problem listed. */
    public static ProblemDetail validationFailed(List<FieldError> errors) {
        ProblemDetail body = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, VALIDATION_FAILED_DETAIL);
        body.setProperty(CODE, VALIDATION_FAILED);
        body.setProperty(ERRORS, errors);
        return body;
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<Object> handleUnexpected(Exception ex, WebRequest request) {
        String correlationId = UUID.randomUUID().toString();
        log.error("Unexpected error [correlationId={}]", correlationId, ex);

        ProblemDetail body = ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, INTERNAL_ERROR_DETAIL);
        body.setProperty(CORRELATION_ID, correlationId);
        return createResponseEntity(body, new HttpHeaders(), HttpStatus.INTERNAL_SERVER_ERROR, request);
    }

    /**
     * An upload over the multipart limit, refused before it reaches a controller (008 research R13).
     * Photos are the only uploads, so it is answered as {@code PHOTO_TOO_LARGE}.
     */
    @Override
    protected ResponseEntity<Object> handleMaxUploadSizeExceededException(
            MaxUploadSizeExceededException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return handleApiProblem(new PhotoTooLargeException(), request);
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
