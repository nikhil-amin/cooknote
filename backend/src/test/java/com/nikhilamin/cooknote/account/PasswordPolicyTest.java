package com.nikhilamin.cooknote.account;

import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.shared.web.FieldError;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** FR-010, FR-011, data-model.md Validation. */
class PasswordPolicyTest {

    private static final WeakPasswordList WEAK = new WeakPasswordList();

    private final PasswordPolicy policy = new PasswordPolicy(WEAK);

    @Test
    void sevenCharactersAreTooShortAndEightAreAccepted() {
        assertThat(code(policy.validate("password", "Zq7#mK2", "cook_book"))).hasValue("PASSWORD_TOO_SHORT");
        assertThat(policy.validate("password", "Zq7#mK2v", "cook_book")).isEmpty();
    }

    @Test
    void maximumIs128CodePoints() {
        assertThat(policy.validate("password", "Zq7#mK2v".repeat(16), "cook_book"))
                .isEmpty();
        assertThat(code(policy.validate("password", "Zq7#mK2v".repeat(16) + "x", "cook_book")))
                .hasValue("PASSWORD_TOO_LONG");
    }

    @Test
    void lengthIsCountedInCodePointsNotUtf16Units() {
        String emoji = "🍳"; // 🍳: one code point, two UTF-16 units
        String exactly128 = emoji.repeat(128);
        assertThat(exactly128.length()).isEqualTo(256);

        assertThat(policy.validate("password", exactly128, "cook_book")).isEmpty();
        assertThat(code(policy.validate("password", exactly128 + emoji, "cook_book")))
                .hasValue("PASSWORD_TOO_LONG");
        assertThat(code(policy.validate("password", emoji.repeat(7), "cook_book")))
                .hasValue("PASSWORD_TOO_SHORT");
    }

    @Test
    void allLowercaseUnlistedPasswordIsAccepted() {
        assertThat(policy.validate("password", "simmeringtomatoes", "cook_book"))
                .isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"password", "PASSWORD", "PassWord", "12345678", "baseball"})
    void listedPasswordIsTooCommonInAnyCase(String password) {
        assertThat(code(policy.validate("password", password, "cook_book"))).hasValue("PASSWORD_TOO_COMMON");
    }

    @Test
    void passwordEqualToUsernameIgnoringCaseIsRejected() {
        assertThat(code(policy.validate("password", "COOK_BOOK_99", "cook_book_99")))
                .hasValue("PASSWORD_MATCHES_USERNAME");
    }

    @Test
    void unchangedPasswordIsRejected() {
        Optional<FieldError> result =
                policy.validateChange("newPassword", "simmeringtomatoes", "cook_book", "simmeringtomatoes"::equals);

        assertThat(result).hasValueSatisfying(error -> {
            assertThat(error.field()).isEqualTo("newPassword");
            assertThat(error.code()).isEqualTo("PASSWORD_UNCHANGED");
        });
        assertThat(policy.validateChange("newPassword", "roastedpeppers", "cook_book", "simmeringtomatoes"::equals))
                .isEmpty();
    }

    @Test
    void spacesAreKeptExactlyAsTyped() {
        // "password" is listed; with a trailing space it is a different, unlisted password.
        assertThat(policy.validate("password", "password ", "cook_book")).isEmpty();
        // Eight spaces count as eight characters: not trimmed to an empty string.
        assertThat(policy.validate("password", "        ", "cook_book")).isEmpty();
        // Spaces are not stripped before comparing with the username.
        assertThat(policy.validate("password", " cook_book_99 ", "cook_book_99"))
                .isEmpty();
    }

    @Test
    void confirmationMustMatchExactly() {
        assertThat(policy.confirmation("passwordConfirmation", "simmering", "simmering"))
                .isEmpty();
        assertThat(code(policy.confirmation("passwordConfirmation", "simmering", "Simmering")))
                .hasValue("PASSWORD_CONFIRMATION_MISMATCH");
        assertThat(code(policy.confirmation("passwordConfirmation", "simmering", "simmering ")))
                .hasValue("PASSWORD_CONFIRMATION_MISMATCH");
    }

    @Test
    void reportsTheGivenField() {
        assertThat(policy.validate("newPassword", "short", "cook_book"))
                .map(FieldError::field)
                .hasValue("newPassword");
    }

    private static Optional<String> code(Optional<FieldError> error) {
        return error.map(FieldError::code);
    }
}
