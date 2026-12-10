package com.nikhilamin.cooknote.account;

import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.shared.web.FieldError;
import java.util.Locale;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/** FR-005, FR-009, research R7. */
class UsernamePolicyTest {

    private final UsernamePolicy policy = new UsernamePolicy();

    @ParameterizedTest
    @ValueSource(strings = {"abc", "Cook_Book", "user_123", "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123"})
    void acceptsLettersDigitsAndUnderscoresFrom3To30(String username) {
        assertThat(policy.validate("username", username)).isEmpty();
        assertThat(policy.isValid(username)).isTrue();
    }

    @Test
    void lengthBoundaries() {
        assertThat(policy.validate("username", "a".repeat(3))).isEmpty();
        assertThat(policy.validate("username", "a".repeat(30))).isEmpty();
        assertThat(policy.validate("username", "a".repeat(2)))
                .extracting(FieldError::code)
                .containsExactly("USERNAME_INVALID");
        assertThat(policy.validate("username", "a".repeat(31)))
                .extracting(FieldError::code)
                .containsExactly("USERNAME_INVALID");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "cook book", // space
                "cook-book", // hyphen
                "café_user", // accented letter
                "аdmin_user", // Cyrillic а
                "cook.book",
                "abc\n"
            })
    void rejectsOtherCharacters(String username) {
        assertThat(policy.validate("username", username)).singleElement().satisfies(error -> {
            assertThat(error.field()).isEqualTo("username");
            assertThat(error.code()).isEqualTo("USERNAME_INVALID");
            assertThat(error.message()).isNotBlank();
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {" cook_book", "cook_book ", " cook_book "})
    void leadingOrTrailingSpacesAreRejectedNotTrimmed(String username) {
        assertThat(policy.validate("username", username))
                .extracting(FieldError::code)
                .containsExactly("USERNAME_INVALID");
    }

    @Test
    void reportsTheGivenField() {
        assertThat(policy.validate("newUsername", "x"))
                .extracting(FieldError::field)
                .containsExactly("newUsername");
    }

    @Test
    void missingUsernameIsInvalid() {
        assertThat(policy.validate("username", null))
                .extracting(FieldError::code)
                .containsExactly("USERNAME_INVALID");
    }

    @ParameterizedTest
    @MethodSource("reservedInEveryCase")
    void reservedNamesAreReservedInAnyCase(String username) {
        assertThat(policy.isReserved(username)).isTrue();
    }

    @Test
    void ordinaryNamesAreNotReserved() {
        assertThat(policy.isReserved("Cook_Book")).isFalse();
        assertThat(policy.isReserved("admins")).isFalse();
    }

    @Test
    void reservedSetMatchesResearchR7() {
        assertThat(UsernamePolicy.RESERVED)
                .containsExactlyInAnyOrder(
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
    }

    static Stream<String> reservedInEveryCase() {
        return UsernamePolicy.RESERVED.stream()
                .flatMap(name -> Stream.of(name, name.toUpperCase(Locale.ROOT), mixedCase(name)));
    }

    private static String mixedCase(String name) {
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            result.append(i % 2 == 0 ? Character.toUpperCase(c) : c);
        }
        return result.toString();
    }
}
