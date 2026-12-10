package com.nikhilamin.cooknote.account;

import com.nikhilamin.cooknote.shared.web.FieldError;

/** Field error codes and user-facing messages from contracts/accounts-api.md. */
final class AccountFieldErrors {

    static final String USERNAME_INVALID = "USERNAME_INVALID";
    static final String PASSWORD_TOO_SHORT = "PASSWORD_TOO_SHORT";
    static final String PASSWORD_TOO_LONG = "PASSWORD_TOO_LONG";
    static final String PASSWORD_TOO_COMMON = "PASSWORD_TOO_COMMON";
    static final String PASSWORD_MATCHES_USERNAME = "PASSWORD_MATCHES_USERNAME";
    static final String PASSWORD_CONFIRMATION_MISMATCH = "PASSWORD_CONFIRMATION_MISMATCH";
    static final String PASSWORD_UNCHANGED = "PASSWORD_UNCHANGED";

    private AccountFieldErrors() {}

    static FieldError usernameInvalid(String field) {
        return new FieldError(field, USERNAME_INVALID, "Use 3 to 30 letters, digits or underscores.");
    }

    static FieldError passwordTooShort(String field) {
        return new FieldError(field, PASSWORD_TOO_SHORT, "Use at least " + PasswordPolicy.MIN_LENGTH + " characters.");
    }

    static FieldError passwordTooLong(String field) {
        return new FieldError(field, PASSWORD_TOO_LONG, "Use at most " + PasswordPolicy.MAX_LENGTH + " characters.");
    }

    static FieldError passwordTooCommon(String field) {
        return new FieldError(field, PASSWORD_TOO_COMMON, "This password is too common. Choose a less guessable one.");
    }

    static FieldError passwordMatchesUsername(String field) {
        return new FieldError(field, PASSWORD_MATCHES_USERNAME, "Your password cannot be the same as your username.");
    }

    static FieldError confirmationMismatch(String field) {
        return new FieldError(field, PASSWORD_CONFIRMATION_MISMATCH, "The passwords do not match.");
    }

    static FieldError passwordUnchanged(String field) {
        return new FieldError(field, PASSWORD_UNCHANGED, "Choose a password different from your current one.");
    }
}
