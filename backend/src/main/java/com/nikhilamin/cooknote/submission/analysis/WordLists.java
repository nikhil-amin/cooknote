package com.nikhilamin.cooknote.submission.analysis;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.core.io.ClassPathResource;

/**
 * The fake analyzer's word lists (research R10), loaded once from
 * {@code submission/fake-analyzer/*.txt}. Lines starting with {@code #} and blank lines are
 * ignored; entries are lower case. Ingredient-like lists also accept simple plurals of their last
 * word ("onions", "tomatoes", "chillies", "curry leaves").
 */
public final class WordLists {

    private static final String BASE = "submission/fake-analyzer/";
    private static final String AFTER_PREFIX = "@after ";

    /** Longest multi-word entry, in words. */
    static final int MAX_WORDS = 4;

    private final Map<String, String> ingredients;
    private final Map<String, String> nonVeg;
    private final Set<String> mainIngredients;
    private final Set<String> units;
    private final List<List<String>> vagueBefore;
    private final List<List<String>> vagueAfter;

    private WordLists(
            Map<String, String> ingredients,
            Map<String, String> nonVeg,
            Set<String> mainIngredients,
            Set<String> units,
            List<List<String>> vagueBefore,
            List<List<String>> vagueAfter) {
        this.ingredients = ingredients;
        this.nonVeg = nonVeg;
        this.mainIngredients = mainIngredients;
        this.units = units;
        this.vagueBefore = vagueBefore;
        this.vagueAfter = vagueAfter;
    }

    public static WordLists load() {
        List<String> vague = read("vague-quantities.txt");
        List<List<String>> before = new ArrayList<>();
        List<List<String>> after = new ArrayList<>();
        for (String phrase : vague) {
            if (phrase.startsWith(AFTER_PREFIX)) {
                after.add(words(phrase.substring(AFTER_PREFIX.length())));
            } else {
                before.add(words(phrase));
            }
        }
        // Longest phrases first, so "a little bit" wins over "a little".
        before.sort((a, b) -> Integer.compare(b.size(), a.size()));
        after.sort((a, b) -> Integer.compare(b.size(), a.size()));
        return new WordLists(
                withPlurals(read("ingredients.txt")),
                withPlurals(read("non-veg.txt")),
                Set.copyOf(read("main-ingredients.txt")),
                Set.copyOf(read("units.txt")),
                List.copyOf(before),
                List.copyOf(after));
    }

    /** The canonical ingredient entry for a lower-case phrase (singular or plural), or null. */
    public String ingredient(String phrase) {
        return ingredients.get(phrase);
    }

    /** The canonical non-veg entry for a lower-case phrase (singular or plural), or null. */
    public String nonVeg(String phrase) {
        return nonVeg.get(phrase);
    }

    public boolean isMainIngredient(String entry) {
        return mainIngredients.contains(entry);
    }

    public boolean isUnit(String word) {
        return units.contains(word);
    }

    /** Vague phrases written before an ingredient, longest first. */
    public List<List<String>> vagueBefore() {
        return vagueBefore;
    }

    /** Vague phrases written after an ingredient ("as required", "to taste"), longest first. */
    public List<List<String>> vagueAfter() {
        return vagueAfter;
    }

    private static Map<String, String> withPlurals(List<String> entries) {
        Map<String, String> forms = new HashMap<>();
        for (String entry : entries) {
            int space = entry.lastIndexOf(' ');
            String head = space < 0 ? "" : entry.substring(0, space + 1);
            String last = entry.substring(space + 1);
            for (String form : plurals(last)) {
                forms.putIfAbsent(head + form, entry);
            }
        }
        // Exact entries always win over a plural of another entry.
        entries.forEach(entry -> forms.put(entry, entry));
        return Map.copyOf(forms);
    }

    static Set<String> plurals(String word) {
        Set<String> forms = new HashSet<>();
        forms.add(word);
        forms.add(word + "s");
        forms.add(word + "es");
        if (word.endsWith("y") && word.length() > 1) {
            forms.add(word.substring(0, word.length() - 1) + "ies");
        }
        if (word.endsWith("f")) {
            forms.add(word.substring(0, word.length() - 1) + "ves");
        }
        if (word.endsWith("fe")) {
            forms.add(word.substring(0, word.length() - 2) + "ves");
        }
        return forms;
    }

    private static List<String> words(String phrase) {
        return List.of(phrase.trim().split("\\s+"));
    }

    private static List<String> read(String file) {
        ClassPathResource resource = new ClassPathResource(BASE + file);
        try (InputStream in = resource.getInputStream()) {
            List<String> lines = new ArrayList<>();
            for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\\R")) {
                String trimmed = line.strip();
                if (!trimmed.isEmpty() && !trimmed.startsWith("#")) {
                    lines.add(trimmed.toLowerCase(Locale.ROOT));
                }
            }
            return List.copyOf(lines);
        } catch (IOException ex) {
            throw new UncheckedIOException("Cannot read fake analyzer word list " + file, ex);
        }
    }
}
