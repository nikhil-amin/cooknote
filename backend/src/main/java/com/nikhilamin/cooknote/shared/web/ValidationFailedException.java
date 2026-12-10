package com.nikhilamin.cooknote.shared.web;

import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;

/**
 * 400 VALIDATION_FAILED with every field problem listed (ADR-0014). Shared by every capability;
 * moved here from the account package by feature 003 without changing its output.
 */
public class ValidationFailedException extends ApiProblemException {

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
