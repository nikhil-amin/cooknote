package com.nikhilamin.cooknote.account;

import static org.assertj.core.api.Assertions.assertThat;

import java.security.SecureRandom;
import org.junit.jupiter.api.Test;

/** OD-05, research R6. */
class WeakPasswordListTest {

    private final WeakPasswordList list = new WeakPasswordList();

    @Test
    void loadsTheBundledResource() {
        assertThat(list.size()).isGreaterThan(10_000);
    }

    @Test
    void matchesIgnoringCase() {
        assertThat(list.contains("password")).isTrue();
        assertThat(list.contains("PASSWORD")).isTrue();
        assertThat(list.contains("qWeRtY")).isTrue();
    }

    @Test
    void doesNotContainARandomString() {
        String alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789";
        SecureRandom random = new SecureRandom();
        StringBuilder candidate = new StringBuilder();
        for (int i = 0; i < 20; i++) {
            candidate.append(alphabet.charAt(random.nextInt(alphabet.length())));
        }

        assertThat(list.contains(candidate.toString())).isFalse();
    }

    @Test
    void nullIsNotListed() {
        assertThat(list.contains(null)).isFalse();
    }
}
