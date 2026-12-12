package com.nikhilamin.cooknote.shared.web;

/**
 * One field problem inside a 400 {@code VALIDATION_FAILED} response ({@code errors[]} member,
 * ADR-0014 extension; 002 contracts/accounts-api.md).
 */
public record FieldError(String field, String code, String message) {

    public static final String REQUIRED = "REQUIRED";
    public static final String INVALID = "INVALID";
    static final String REQUIRED_MESSAGE = "This field is required.";

    public static FieldError required(String field) {
        return new FieldError(field, REQUIRED, REQUIRED_MESSAGE);
    }
}
