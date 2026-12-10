package com.nikhilamin.cooknote.account;

import com.nikhilamin.cooknote.shared.web.FieldError;
import java.util.Optional;
import java.util.function.Predicate;
import org.springframework.stereotype.Component;

/**
 * Password rules (FR-010, FR-011, data-model.md Validation). Length is counted in Unicode code
 * points; the password is used exactly as typed (spaces are kept). At most one problem is
 * reported per field, in rule order.
 */
@Component
public class PasswordPolicy {

    public static final int MIN_LENGTH = 8;
    public static final int MAX_LENGTH = 128;

    private final WeakPasswordList weakPasswords;

    public PasswordPolicy(WeakPasswordList weakPasswords) {
        this.weakPasswords = weakPasswords;
    }

    /** Rules for a new password at registration. */
    public Optional<FieldError> validate(String field, String password, String username) {
        return validateChange(field, password, username, candidate -> false);
    }

    /**
     * Rules for a new password at a password change. {@code matchesCurrent} is consulted last, so
     * the (slow) hash comparison runs only for an otherwise acceptable password.
     */
    public Optional<FieldError> validateChange(
            String field, String password, String username, Predicate<String> matchesCurrent) {
        int length = password.codePointCount(0, password.length());
        if (length < MIN_LENGTH) {
            return Optional.of(AccountFieldErrors.passwordTooShort(field));
        }
        if (length > MAX_LENGTH) {
            return Optional.of(AccountFieldErrors.passwordTooLong(field));
        }
        if (weakPasswords.contains(password)) {
            return Optional.of(AccountFieldErrors.passwordTooCommon(field));
        }
        if (username != null && password.equalsIgnoreCase(username)) {
            return Optional.of(AccountFieldErrors.passwordMatchesUsername(field));
        }
        if (matchesCurrent.test(password)) {
            return Optional.of(AccountFieldErrors.passwordUnchanged(field));
        }
        return Optional.empty();
    }

    /** The confirmation must equal the password exactly. */
    public Optional<FieldError> confirmation(String field, String password, String confirmation) {
        return password.equals(confirmation)
                ? Optional.empty()
                : Optional.of(AccountFieldErrors.confirmationMismatch(field));
    }
}
