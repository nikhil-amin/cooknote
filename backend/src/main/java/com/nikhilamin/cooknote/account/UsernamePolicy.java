package com.nikhilamin.cooknote.account;

import com.nikhilamin.cooknote.shared.web.FieldError;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Username rules (FR-005, FR-009, research R7). ASCII letters, digits and underscores only, which
 * rules out look-alike characters. Input is never trimmed. A reserved name is not a field error:
 * it is reported as 409 USERNAME_UNAVAILABLE, the same as a taken name.
 */
@Component
public class UsernamePolicy {

    static final Pattern PATTERN = Pattern.compile("[A-Za-z0-9_]{3,30}");

    static final Set<String> RESERVED = Set.of(
            "admin",
            "administrator",
            "api",
            "support",
            "root",
            "cooknote",
            "system",
            "null",
            "undefined",
            "me",
            "account",
            "login",
            "logout",
            "register",
            "settings");

    /** Returns the format problems for {@code username} reported on {@code field}; empty if valid. */
    public List<FieldError> validate(String field, String username) {
        if (username == null || !PATTERN.matcher(username).matches()) {
            return List.of(AccountFieldErrors.usernameInvalid(field));
        }
        return List.of();
    }

    public boolean isValid(String username) {
        return username != null && PATTERN.matcher(username).matches();
    }

    /** Reserved names are compared in lowercase, so every case variant is reserved. */
    public boolean isReserved(String username) {
        return username != null && RESERVED.contains(username.toLowerCase(Locale.ROOT));
    }
}
