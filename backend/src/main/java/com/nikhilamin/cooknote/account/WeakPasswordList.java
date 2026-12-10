package com.nikhilamin.cooknote.account;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * The bundled common-weak-password list (SecLists 10k-most-common, MIT; OD-05, research R6),
 * loaded once into an immutable lowercase set. Offline: no external service is called.
 */
@Component
public class WeakPasswordList {

    static final String RESOURCE = "account/weak-passwords.txt";

    private final Set<String> entries;

    public WeakPasswordList() {
        this.entries = load(RESOURCE);
    }

    /** True when the password, ignoring case, is on the list. */
    public boolean contains(String password) {
        return password != null && entries.contains(password.toLowerCase(Locale.ROOT));
    }

    public int size() {
        return entries.size();
    }

    private static Set<String> load(String resource) {
        Set<String> result = new HashSet<>();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new ClassPathResource(resource).getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (!line.isEmpty()) {
                    result.add(line.toLowerCase(Locale.ROOT));
                }
            }
        } catch (IOException ex) {
            throw new UncheckedIOException("Cannot load the weak-password list " + resource, ex);
        }
        return Set.copyOf(result);
    }
}
