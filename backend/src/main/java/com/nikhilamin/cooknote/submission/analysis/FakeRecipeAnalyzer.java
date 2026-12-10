package com.nikhilamin.cooknote.submission.analysis;

import com.nikhilamin.cooknote.submission.SubmissionProperties;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * The deterministic, rule-based analyzer of the MVP (ADR-0005, FR-008–FR-011, research R10). It
 * never calls a paid or live AI service. It copies words from the text rather than interpreting
 * them, so it cannot invent ingredients, quantities or durations; whatever it cannot read is left
 * empty with a note. Output is JSON in the analyzer output schema, validated like any provider's.
 */
@Component
public class FakeRecipeAnalyzer implements RecipeAnalyzer {

    static final int MAX_NOTES = 20;
    static final int TITLE_MAX = 60;

    private static final String NUMBER_WORD =
            "one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|thirteen|fourteen|fifteen|sixteen"
                    + "|seventeen|eighteen|nineteen|twenty|twenty-five|thirty|thirty-five|forty|forty-five|fifty"
                    + "|sixty|ninety";
    private static final Map<String, Double> NUMBER_VALUES = Map.ofEntries(
            Map.entry("a", 1.0),
            Map.entry("an", 1.0),
            Map.entry("one", 1.0),
            Map.entry("two", 2.0),
            Map.entry("three", 3.0),
            Map.entry("four", 4.0),
            Map.entry("five", 5.0),
            Map.entry("six", 6.0),
            Map.entry("seven", 7.0),
            Map.entry("eight", 8.0),
            Map.entry("nine", 9.0),
            Map.entry("ten", 10.0),
            Map.entry("eleven", 11.0),
            Map.entry("twelve", 12.0),
            Map.entry("thirteen", 13.0),
            Map.entry("fourteen", 14.0),
            Map.entry("fifteen", 15.0),
            Map.entry("sixteen", 16.0),
            Map.entry("seventeen", 17.0),
            Map.entry("eighteen", 18.0),
            Map.entry("nineteen", 19.0),
            Map.entry("twenty", 20.0),
            Map.entry("twenty-five", 25.0),
            Map.entry("thirty", 30.0),
            Map.entry("thirty-five", 35.0),
            Map.entry("forty", 40.0),
            Map.entry("forty-five", 45.0),
            Map.entry("fifty", 50.0),
            Map.entry("sixty", 60.0),
            Map.entry("ninety", 90.0),
            Map.entry("half a", 0.5),
            Map.entry("half an", 0.5));
    private static final Set<String> QUANTITY_WORDS = Set.of(
            "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve", "half");

    /** Words: numbers with fractions or ranges, single fraction characters, or letters with inner - or '. */
    private static final Pattern TOKEN =
            Pattern.compile("\\d+(?:[./]\\d+)?[½¼¾⅓⅔]?(?:-\\d+(?:[./]\\d+)?)?|[½¼¾⅓⅔]|\\p{L}+(?:[-'’]\\p{L}+)*");

    private static final Pattern NUMERIC = Pattern.compile("\\d+(?:[./]\\d+)?[½¼¾⅓⅔]?(?:-\\d+(?:[./]\\d+)?)?|[½¼¾⅓⅔]");
    private static final Pattern CLAUSE_BREAK = Pattern.compile("[,;:.!?()\\n\\r]");
    private static final Set<String> CLAUSE_WORDS = Set.of("and", "or", "with", "&", "then", "plus");

    private static final String AMOUNT = "(?<num>\\d+(?:\\.\\d+)?[½¼¾]?|[½¼¾]|half an?|an?|" + NUMBER_WORD + ")"
            + "\\s*(?<unit>hours?|hrs?|minutes?|mins?)\\b";
    private static final Pattern AMOUNT_PATTERN =
            Pattern.compile("(?<![\\p{L}\\d-])" + AMOUNT, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern RANGE =
            Pattern.compile("\\d+\\s*(?:-|to)\\s*\\d+\\s*(?:hours?|hrs?|minutes?|mins?)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern PREP_LABEL =
            Pattern.compile("\\b(?:prep|preparation)\\s+time\\s*[:\\-–]?\\s*" + AMOUNT, Pattern.CASE_INSENSITIVE);
    private static final Pattern COOK_LABEL =
            Pattern.compile("\\b(?:cook|cooking)\\s+time\\s*[:\\-–]?\\s*" + AMOUNT, Pattern.CASE_INSENSITIVE);
    private static final Pattern LABEL_LINE =
            Pattern.compile("^(?:prep|preparation|cook|cooking|total)\\s+time\\b", Pattern.CASE_INSENSITIVE);

    private static final Pattern COOKING_VERB = Pattern.compile(
            "\\b(?:cook(?:s|ed|ing)?|fr(?:y|ies|ied|ying)|deep-fry|stir-fry|boil(?:s|ed|ing)?|simmer(?:s|ed|ing)?"
                    + "|bak(?:e|es|ed|ing)|roast(?:s|ed|ing)?|steam(?:s|ed|ing)?|pressure-cook(?:s|ed|ing)?"
                    + "|saut[ée](?:s|ed|ing)?|heat(?:s|ed|ing)?|temper(?:s|ed|ing)?|grill(?:s|ed|ing)?"
                    + "|toast(?:s|ed|ing)?)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern PREP_VERB = Pattern.compile(
            "\\b(?:chop(?:s|ped|ping)?|cut(?:s|ting)?|slic(?:e|es|ed|ing)|dic(?:e|es|ed|ing)|grind(?:s|ing)?"
                    + "|knead(?:s|ed|ing)?|mix(?:es|ed|ing)?|peel(?:s|ed|ing)?|grat(?:e|es|ed|ing)"
                    + "|minc(?:e|es|ed|ing))\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern RESTING = Pattern.compile(
            "\\b(?:marinat\\w*|marinade\\w*|soak\\w*|ferment\\w*|rest(?:s|ed|ing)?\\s+(?:for|overnight))\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern SERVINGS = Pattern.compile(
            "\\b(?:serves\\s+(?:\\d+|" + NUMBER_WORD + ")(?:\\s+(?:people|persons))?"
                    + "|for\\s+(?:\\d+|" + NUMBER_WORD + ")\\s+(?:people|persons)"
                    + "|(?:\\d+|" + NUMBER_WORD + ")\\s+(?:servings|portions)"
                    + "|makes\\s+(?:\\d+|" + NUMBER_WORD + ")\\s+\\p{L}+)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern RECIPE_TITLE =
            Pattern.compile("^recipe\\s*[:\\-–]\\s*(.+)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern CONNECTIVE =
            Pattern.compile("^(?:then|now|after that|next)\\b[,]?\\s*", Pattern.CASE_INSENSITIVE);

    private final WordLists words;
    private final boolean failureSimulation;

    @Autowired
    public FakeRecipeAnalyzer(SubmissionProperties properties) {
        this(WordLists.load(), properties.fakeFailureSimulation());
    }

    FakeRecipeAnalyzer(WordLists words, boolean failureSimulation) {
        this.words = words;
        this.failureSimulation = failureSimulation;
    }

    @Override
    public AnalyzerResult analyze(AnalysisRequest request) {
        String text = request.originalText();
        if (failureSimulation) {
            FakeFailureSimulation.Parsed parsed = FakeFailureSimulation.parse(text, request.attemptNumber());
            if (parsed.mode().isPresent()) {
                return FakeFailureSimulation.outcome(parsed.mode().get());
            }
            text = parsed.text();
        }
        return new AnalyzerResult.RawOutput(DraftValidator.toJson(parse(text)));
    }

    /** Steps 1–8 of research R10. */
    Draft parse(String text) {
        Notes notes = new Notes();

        // Name (step 6) comes first because a title line is not part of the recipe body.
        Title title = title(text);
        String body = title.lineEnd() < 0 ? text : text.substring(title.lineEnd());

        List<Token> tokens = tokenize(body);
        List<Draft.Ingredient> ingredients = ingredients(body, tokens, notes);
        List<Sentence> sentences = sentences(body);
        String servings = servings(body);
        List<String> steps = steps(sentences, servings);
        Integer[] minutes = durations(body, sentences, notes);
        String classification = classification(body, tokens, notes);

        String name = title.name();
        if (name == null) {
            name = fallbackName(ingredients);
            notes.addFirst("Check the recipe name: the description does not give one.");
        }
        if (ingredients.isEmpty()) {
            notes.add("No ingredients were recognised. Add them during review.");
        }
        return new Draft(name, classification, ingredients, steps, minutes[0], minutes[1], servings, notes.list());
    }

    // --- Step 6: name ---------------------------------------------------------------------------

    private record Title(@Nullable String name, int lineEnd) {}

    private Title title(String text) {
        String[] lines = text.split("\\R", -1);
        int offset = 0;
        int first = -1;
        for (int i = 0; i < lines.length; i++) {
            if (!lines[i].isBlank()) {
                first = i;
                break;
            }
            offset += lines[i].length() + 1;
        }
        if (first < 0) {
            return new Title(null, -1);
        }
        boolean moreLines = false;
        for (int i = first + 1; i < lines.length; i++) {
            if (!lines[i].isBlank()) {
                moreLines = true;
                break;
            }
        }
        String line = lines[first].strip();
        int lineEnd = Math.min(text.length(), lineEndOffset(text, offset));
        Matcher labelled = RECIPE_TITLE.matcher(line);
        if (labelled.matches() && !labelled.group(1).isBlank()) {
            return new Title(labelled.group(1).strip(), lineEnd);
        }
        boolean looksLikeTitle = moreLines
                && line.codePointCount(0, line.length()) <= TITLE_MAX
                && !line.substring(0, line.length() - 1).matches(".*[.!?].*")
                && !COOKING_VERB.matcher(line).find()
                && !PREP_VERB.matcher(line).find()
                && !LABEL_LINE.matcher(line).find()
                && !SERVINGS.matcher(line).find();
        if (looksLikeTitle) {
            String name =
                    line.endsWith(":") ? line.substring(0, line.length() - 1).strip() : line;
            if (!name.isBlank()) {
                return new Title(name, lineEnd);
            }
        }
        return new Title(null, -1);
    }

    private static int lineEndOffset(String text, int lineStart) {
        int end = lineStart;
        while (end < text.length() && text.charAt(end) != '\n' && text.charAt(end) != '\r') {
            end++;
        }
        return end;
    }

    private String fallbackName(List<Draft.Ingredient> ingredients) {
        for (Draft.Ingredient ingredient : ingredients) {
            String entry = words.ingredient(ingredient.name().toLowerCase(Locale.ROOT));
            if (entry != null && words.isMainIngredient(entry)) {
                return capitalise(entry) + " recipe";
            }
        }
        if (!ingredients.isEmpty()) {
            String entry = words.ingredient(ingredients.getFirst().name().toLowerCase(Locale.ROOT));
            return capitalise(entry != null ? entry : ingredients.getFirst().name()) + " recipe";
        }
        return "Untitled recipe";
    }

    // --- Steps 2 and 3: ingredients, quantities and units -------------------------------------

    private record Token(String text, String lower, int start, int end) {}

    private static List<Token> tokenize(String text) {
        List<Token> tokens = new ArrayList<>();
        Matcher matcher = TOKEN.matcher(text);
        while (matcher.find()) {
            String word = matcher.group();
            tokens.add(new Token(word, word.toLowerCase(Locale.ROOT), matcher.start(), matcher.end()));
        }
        return tokens;
    }

    /** A dictionary match: canonical entry and the token range it covers. */
    private record Match(String entry, int from, int to) {}

    private @Nullable Match matchAt(String text, List<Token> tokens, int i, boolean nonVeg) {
        for (int length = Math.min(WordLists.MAX_WORDS, tokens.size() - i); length >= 1; length--) {
            StringBuilder phrase = new StringBuilder(tokens.get(i).lower());
            boolean contiguous = true;
            for (int k = i + 1; k < i + length; k++) {
                if (!text.substring(tokens.get(k - 1).end(), tokens.get(k).start())
                        .equals(" ")) {
                    contiguous = false;
                    break;
                }
                phrase.append(' ').append(tokens.get(k).lower());
            }
            if (!contiguous) {
                continue;
            }
            String entry = nonVeg ? words.nonVeg(phrase.toString()) : words.ingredient(phrase.toString());
            if (entry != null) {
                return new Match(entry, i, i + length);
            }
        }
        return null;
    }

    private List<Draft.Ingredient> ingredients(String text, List<Token> tokens, Notes notes) {
        List<Draft.Ingredient> found = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        int i = 0;
        while (i < tokens.size()) {
            Match match = matchAt(text, tokens, i, false);
            if (match == null) {
                i++;
                continue;
            }
            // "4 cloves of garlic": a unit word followed by "of" or by another ingredient is a unit.
            if (match.to() - match.from() == 1 && words.isUnit(tokens.get(i).lower()) && match.to() < tokens.size()) {
                Token next = tokens.get(match.to());
                if (sameClause(text, tokens, match.to())
                        && (next.lower().equals("of") || matchAt(text, tokens, match.to(), false) != null)) {
                    i++;
                    continue;
                }
            }
            // "the dal" after "toor dal", "the rice" after "basmati rice": a later mention, not a new ingredient.
            boolean shorterMention = seen.stream().anyMatch(entry -> entry.endsWith(" " + match.entry()));
            if (!shorterMention && seen.add(match.entry())) {
                String name = text.substring(
                        tokens.get(match.from()).start(),
                        tokens.get(match.to() - 1).end());
                String[] quantityAndUnit = quantityAndUnit(text, tokens, match);
                found.add(new Draft.Ingredient(name, quantityAndUnit[0], quantityAndUnit[1]));
                if (quantityAndUnit[0] == null && quantityAndUnit[1] == null) {
                    notes.add("No quantity given for " + name + ".");
                }
            }
            i = match.to();
        }
        return found;
    }

    /** True if token {@code k} continues the clause of token {@code k - 1}. */
    private static boolean sameClause(String text, List<Token> tokens, int k) {
        if (k <= 0 || k >= tokens.size()) {
            return false;
        }
        String gap = text.substring(tokens.get(k - 1).end(), tokens.get(k).start());
        return !CLAUSE_BREAK.matcher(gap).find();
    }

    /** Quantity and unit copied exactly as written (FR-AI-04, FR-AI-05, FR-AI-07). */
    private String[] quantityAndUnit(String text, List<Token> tokens, Match match) {
        // The words of the same clause directly before the ingredient.
        int start = match.from();
        while (start > 0
                && sameClause(text, tokens, start)
                && !CLAUSE_WORDS.contains(tokens.get(start - 1).lower())) {
            start--;
        }
        int end = match.from(); // exclusive
        if (end > start && tokens.get(end - 1).lower().equals("of")) {
            end--;
        }

        String quantity = null;
        String unit = null;
        int vague = end > start ? vagueBefore(tokens, start, end) : -1;
        if (vague >= 0) {
            // "a handful of peanuts", "some oil": the phrase is the quantity, as written.
            quantity = span(text, tokens, vague, end);
        } else if (end > start && words.isUnit(tokens.get(end - 1).lower())) {
            unit = tokens.get(end - 1).text();
            int quantityStart = numberStart(tokens, start, end - 1, true);
            if (quantityStart >= 0) {
                quantity = span(text, tokens, quantityStart, end - 1);
            }
        } else if (end > start) {
            int quantityStart = numberStart(tokens, start, end, false);
            if (quantityStart >= 0) {
                quantity = span(text, tokens, quantityStart, end);
            } else if (end - start >= 2 && tokens.get(end - 1).lower().endsWith("ed")) {
                // "2 chopped tomatoes", "1 sliced onion": the number, without the describing word.
                int numberBeforeWord = numberStart(tokens, start, end - 1, false);
                if (numberBeforeWord >= 0) {
                    quantity = span(text, tokens, numberBeforeWord, end - 1);
                }
            }
        }
        if (quantity == null && unit == null) {
            quantity = vagueAfter(text, tokens, match.to());
        }
        return new String[] {quantity, unit};
    }

    /** Start of the number directly before {@code end}, or -1. "a"/"an" count only before a unit. */
    private static int numberStart(List<Token> tokens, int start, int end, boolean beforeUnit) {
        int k = end;
        while (k > start && isNumber(tokens.get(k - 1))) {
            k--;
        }
        if (k < end) {
            // "half a cup": "half" before the number-like "a".
            return k;
        }
        if (end - start >= 2
                && tokens.get(end - 2).lower().equals("half")
                && (tokens.get(end - 1).lower().equals("a")
                        || tokens.get(end - 1).lower().equals("an"))) {
            return end - 2;
        }
        if (beforeUnit
                && end > start
                && (tokens.get(end - 1).lower().equals("a")
                        || tokens.get(end - 1).lower().equals("an"))) {
            return end - 1;
        }
        return -1;
    }

    private static boolean isNumber(Token token) {
        return NUMERIC.matcher(token.text()).matches() || QUANTITY_WORDS.contains(token.lower());
    }

    private int vagueBefore(List<Token> tokens, int start, int end) {
        for (List<String> phrase : words.vagueBefore()) {
            int from = end - phrase.size();
            if (from < start) {
                continue;
            }
            boolean equal = true;
            for (int k = 0; k < phrase.size(); k++) {
                if (!tokens.get(from + k).lower().equals(phrase.get(k))) {
                    equal = false;
                    break;
                }
            }
            if (equal) {
                return from;
            }
        }
        return -1;
    }

    private @Nullable String vagueAfter(String text, List<Token> tokens, int after) {
        for (List<String> phrase : words.vagueAfter()) {
            if (after + phrase.size() > tokens.size()) {
                continue;
            }
            boolean equal = true;
            for (int k = 0; k < phrase.size(); k++) {
                if (!sameClause(text, tokens, after + k)
                        || !tokens.get(after + k).lower().equals(phrase.get(k))) {
                    equal = false;
                    break;
                }
            }
            if (equal) {
                return span(text, tokens, after, after + phrase.size());
            }
        }
        return null;
    }

    private static String span(String text, List<Token> tokens, int from, int to) {
        return text.substring(tokens.get(from).start(), tokens.get(to - 1).end());
    }

    // --- Step 1: steps --------------------------------------------------------------------------

    private record Sentence(String text, String terminator) {}

    /** Sentences split on . ! ? (not inside a number such as 1.5) and line breaks. */
    private static List<Sentence> sentences(String text) {
        List<Sentence> sentences = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            boolean decimalPoint = c == '.'
                    && i > 0
                    && i + 1 < text.length()
                    && Character.isDigit(text.charAt(i - 1))
                    && Character.isDigit(text.charAt(i + 1));
            if ((c == '.' || c == '!' || c == '?') && !decimalPoint) {
                add(sentences, current, String.valueOf(c));
            } else if (c == '\n' || c == '\r') {
                add(sentences, current, "");
            } else {
                current.append(c);
            }
        }
        add(sentences, current, "");
        return sentences;
    }

    private static void add(List<Sentence> sentences, StringBuilder current, String terminator) {
        String value = current.toString().strip().replaceAll("\\s+", " ");
        current.setLength(0);
        if (!value.isEmpty() && value.codePoints().anyMatch(Character::isLetterOrDigit)) {
            sentences.add(new Sentence(value, terminator));
        }
    }

    private static List<String> steps(List<Sentence> sentences, @Nullable String servings) {
        List<String> steps = new ArrayList<>();
        for (Sentence sentence : sentences) {
            String value = sentence.text();
            if (LABEL_LINE.matcher(value).find()) {
                continue;
            }
            if (servings != null && value.equalsIgnoreCase(servings)) {
                continue;
            }
            value = CONNECTIVE.matcher(value).replaceFirst("");
            if (value.isEmpty()) {
                continue;
            }
            steps.add(capitalise(value) + sentence.terminator());
        }
        return steps;
    }

    // --- Step 4: durations ---------------------------------------------------------------------

    /** [prep, cook] minutes, each null unless explicit for every sentence of its kind (ADR-0009). */
    private static Integer[] durations(String text, List<Sentence> sentences, Notes notes) {
        Integer labelledPrep = labelled(PREP_LABEL, text);
        Integer labelledCook = labelled(COOK_LABEL, text);

        int prepTotal = 0;
        int cookTotal = 0;
        int prepSentences = 0;
        int cookSentences = 0;
        boolean prepVague = false;
        boolean cookVague = false;
        boolean restingIgnored = false;
        for (Sentence sentence : sentences) {
            String value = sentence.text();
            if (LABEL_LINE.matcher(value).find()) {
                continue;
            }
            Integer amount = amount(value);
            if (RESTING.matcher(value).find()) {
                restingIgnored |=
                        amount != null || AMOUNT_PATTERN.matcher(value).find();
                continue;
            }
            if (COOKING_VERB.matcher(value).find()) {
                cookSentences++;
                if (amount == null) {
                    cookVague = true;
                } else {
                    cookTotal += amount;
                }
            } else if (PREP_VERB.matcher(value).find()) {
                prepSentences++;
                if (amount == null) {
                    prepVague = true;
                } else {
                    prepTotal += amount;
                }
            }
        }

        Integer prep = labelledPrep;
        if (prep == null && prepSentences > 0) {
            if (prepVague) {
                notes.add("Preparation time is not stated for every preparation step, so it is not specified.");
            } else {
                prep = prepTotal;
            }
        }
        Integer cook = labelledCook;
        if (cook == null && cookSentences > 0) {
            if (cookVague) {
                notes.add("Cooking time is not stated for every cooking step, so it is not specified.");
            } else {
                cook = cookTotal;
            }
        }
        if (restingIgnored) {
            notes.add("Marinating, soaking or resting time is not counted as preparation time.");
        }
        return new Integer[] {cap(prep), cap(cook)};
    }

    private static @Nullable Integer cap(@Nullable Integer minutes) {
        return minutes != null && minutes > 10_080 ? null : minutes;
    }

    private static @Nullable Integer labelled(Pattern label, String text) {
        Matcher matcher = label.matcher(text);
        return matcher.find() ? minutes(matcher.group("num"), matcher.group("unit")) : null;
    }

    /** Total explicit minutes in one sentence, or null if none or any amount is not exact. */
    private static @Nullable Integer amount(String sentence) {
        if (RANGE.matcher(sentence).find()) {
            return null;
        }
        Matcher matcher = AMOUNT_PATTERN.matcher(sentence);
        Integer total = null;
        while (matcher.find()) {
            Integer minutes = minutes(matcher.group("num"), matcher.group("unit"));
            if (minutes == null) {
                return null;
            }
            total = (total == null ? 0 : total) + minutes;
        }
        return total;
    }

    private static @Nullable Integer minutes(String number, String unit) {
        Double value = numberValue(number.toLowerCase(Locale.ROOT));
        if (value == null) {
            return null;
        }
        double minutes = unit.toLowerCase(Locale.ROOT).startsWith("h") ? value * 60 : value;
        if (minutes != Math.rint(minutes)) {
            return null;
        }
        return (int) minutes;
    }

    private static @Nullable Double numberValue(String number) {
        Double word = NUMBER_VALUES.get(number.replaceAll("\\s+", " "));
        if (word != null) {
            return word;
        }
        double fraction = 0;
        String digits = number;
        if (digits.endsWith("½")) {
            fraction = 0.5;
            digits = digits.substring(0, digits.length() - 1);
        } else if (digits.endsWith("¼")) {
            fraction = 0.25;
            digits = digits.substring(0, digits.length() - 1);
        } else if (digits.endsWith("¾")) {
            fraction = 0.75;
            digits = digits.substring(0, digits.length() - 1);
        }
        try {
            return (digits.isEmpty() ? 0 : Double.parseDouble(digits)) + fraction;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    // --- Steps 5 and 7: classification and servings ------------------------------------------

    private String classification(String text, List<Token> tokens, Notes notes) {
        Set<String> found = new LinkedHashSet<>();
        for (int i = 0; i < tokens.size(); i++) {
            Match match = matchAt(text, tokens, i, true);
            if (match != null) {
                found.add(match.entry());
                i = match.to() - 1;
            }
        }
        if (found.isEmpty()) {
            return "VEG";
        }
        if (found.stream().allMatch(entry -> entry.startsWith("egg"))) {
            notes.add("Egg is the only non-vegetarian ingredient; check the classification if you treat egg as"
                    + " vegetarian.");
        }
        return "NON_VEG";
    }

    private static @Nullable String servings(String text) {
        Matcher matcher = SERVINGS.matcher(text);
        return matcher.find() ? matcher.group() : null;
    }

    // --- Helpers --------------------------------------------------------------------------------

    private static String capitalise(String value) {
        if (value.isEmpty()) {
            return value;
        }
        int first = value.codePointAt(0);
        return new String(Character.toChars(Character.toUpperCase(first)))
                + value.substring(Character.charCount(first));
    }

    /** Notes in order, at most {@value #MAX_NOTES}, without duplicates (FR-AI-12). */
    private static final class Notes {
        private final List<String> values = new ArrayList<>();

        void add(String note) {
            if (!values.contains(note)) {
                values.add(note);
            }
        }

        void addFirst(String note) {
            if (!values.contains(note)) {
                values.addFirst(note);
            }
        }

        List<String> list() {
            return values.size() <= MAX_NOTES ? List.copyOf(values) : List.copyOf(values.subList(0, MAX_NOTES));
        }
    }
}
