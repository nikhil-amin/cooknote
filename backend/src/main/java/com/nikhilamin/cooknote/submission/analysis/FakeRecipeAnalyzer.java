package com.nikhilamin.cooknote.submission.analysis;

import com.nikhilamin.cooknote.submission.SubmissionProperties;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * The deterministic, rule-based analyzer of the MVP (ADR-0005, 003 research R10, 010
 * contracts/analyzer-contract.md). It never calls a paid or live AI service. It copies words from the
 * texts rather than interpreting them, so it cannot invent ingredients, quantities or durations;
 * whatever it cannot read is left empty. Output is JSON in the analyzer output schema, validated like
 * any provider's.
 */
@Component
@ConditionalOnProperty(name = "spring.ai.model.chat", havingValue = FakeRecipeAnalyzer.ID, matchIfMissing = true)
public class FakeRecipeAnalyzer implements RecipeAnalyzer {

    private static final Logger log = LoggerFactory.getLogger(FakeRecipeAnalyzer.class);
    static final String ID = "fake";

    private static final AnalyzerInfo INFO = new AnalyzerInfo(ID, ID, ID);
    private static final Usage NOTHING = new Usage("fake", "fake", 0, 0, false);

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

    private static final Pattern LIST_MARKER = Pattern.compile("^(?:[-*•·]|\\d+[.)](?=\\s))\\s*");

    private final WordLists words;
    private final boolean failureSimulation;

    @Autowired
    public FakeRecipeAnalyzer(SubmissionProperties properties) {
        this(WordLists.load(), properties.fakeFailureSimulation());
        log.info("Recipe analyzer: fake");
    }

    FakeRecipeAnalyzer(WordLists words, boolean failureSimulation) {
        this.words = words;
        this.failureSimulation = failureSimulation;
    }

    @Override
    public AnalyzerInfo info() {
        return INFO;
    }

    @Override
    public AnalyzerResult analyze(AnalysisRequest request) {
        String method = request.method();
        if (failureSimulation) {
            FakeFailureSimulation.Parsed parsed = FakeFailureSimulation.parse(method, request.attemptNumber());
            if (parsed.mode().isPresent()) {
                return free(FakeFailureSimulation.outcome(parsed.mode().get()));
            }
            method = parsed.text();
        }
        Draft draft = parse(request.title(), request.ingredients(), method);
        return new AnalyzerResult.RawOutput(DraftValidator.toJson(draft), NOTHING);
    }

    private static AnalyzerResult free(AnalyzerResult result) {
        return switch (result) {
            case AnalyzerResult.RawOutput raw -> new AnalyzerResult.RawOutput(raw.body(), NOTHING);
            case AnalyzerResult.ProviderFailure failure ->
                new AnalyzerResult.ProviderFailure(failure.category(), failure.detail(), NOTHING);
        };
    }

    /**
     * Steps 1–8 of 003 research R10. Title and ingredients are null only for entries with one text,
     * created before feature 010; the name and ingredients are then read from that text.
     */
    Draft parse(@Nullable String title, @Nullable String ingredientLines, String method) {
        // Name comes first because, without a title, a title line is not part of the recipe body.
        Title found = title == null ? title(method) : new Title(title.strip(), -1);
        String body = found.lineEnd() < 0 ? method : method.substring(found.lineEnd());

        List<Draft.Ingredient> ingredients =
                ingredientLines == null ? ingredients(body, tokenize(body)) : ingredientLines(ingredientLines);
        List<Sentence> sentences = sentences(body);
        String servings = servings(body);
        List<String> steps = steps(sentences, servings);
        Integer[] minutes = durations(body, sentences);
        String classification = classification(title, ingredientLines, method);

        String name = found.name();
        if (name == null) {
            name = fallbackName(ingredients);
        }
        return new Draft(name, classification, ingredients, steps, minutes[0], minutes[1], servings);
    }

    // --- Ingredient lines -----------------------------------------------------------------------

    /** One ingredient per non-blank line, without any list marker. */
    private List<Draft.Ingredient> ingredientLines(String lines) {
        return lines.lines()
                .map(line -> LIST_MARKER.matcher(line.strip()).replaceFirst("").strip())
                .filter(line -> !line.isEmpty())
                .map(this::ingredientLine)
                .toList();
    }

    /**
     * Splits a leading quantity and unit, or a trailing vague quantity, from the name. The whole line
     * is the name when nothing is recognised or nothing would be left of it.
     */
    private Draft.Ingredient ingredientLine(String line) {
        List<Token> tokens = tokenize(line);
        String quantity = null;
        String unit = null;
        int next = 0;

        int vague = leadingVague(tokens);
        int number = vague > 0 ? 0 : leadingNumber(line, tokens);
        if (vague > 0) {
            quantity = span(line, tokens, 0, vague);
            next = vague;
        } else if (number > 0) {
            quantity = span(line, tokens, 0, number);
            next = number;
            if (next + 1 < tokens.size() && words.isUnit(tokens.get(next).lower())) {
                unit = tokens.get(next).text();
                next++;
            }
        } else if (tokens.size() > 2
                && words.isUnit(tokens.getFirst().lower())
                && tokens.get(1).lower().equals("of")) {
            unit = tokens.getFirst().text();
            next = 1;
        }
        if (next > 0 && next + 1 < tokens.size() && tokens.get(next).lower().equals("of")) {
            next++;
        }
        if (next > 0 && next < tokens.size()) {
            return new Draft.Ingredient(line.substring(tokens.get(next).start()).strip(), quantity, unit);
        }
        return trailingVague(line, tokens);
    }

    /** How many tokens the vague phrase at the start of a line covers, or 0. */
    private int leadingVague(List<Token> tokens) {
        for (List<String> phrase : words.vagueBefore()) {
            if (phrase.size() < tokens.size() && matches(tokens, 0, phrase)) {
                return phrase.size();
            }
        }
        return 0;
    }

    /** How many tokens the number at the start of a line covers, or 0. */
    private int leadingNumber(String line, List<Token> tokens) {
        int k = 0;
        while (k < tokens.size() && isNumber(tokens.get(k)) && (k == 0 || adjacent(line, tokens, k))) {
            k++;
        }
        boolean half = !tokens.isEmpty() && tokens.getFirst().lower().equals("half");
        if (half && k == 1 && tokens.size() > 1 && isArticle(tokens.get(1))) {
            return 2;
        }
        if (k == 0
                && tokens.size() > 1
                && isArticle(tokens.getFirst())
                && words.isUnit(tokens.get(1).lower())) {
            return 1;
        }
        return k;
    }

    private static boolean adjacent(String line, List<Token> tokens, int k) {
        return line.substring(tokens.get(k - 1).end(), tokens.get(k).start()).isBlank();
    }

    private static boolean isArticle(Token token) {
        return token.lower().equals("a") || token.lower().equals("an");
    }

    private Draft.Ingredient trailingVague(String line, List<Token> tokens) {
        for (List<String> phrase : words.vagueAfter()) {
            int from = tokens.size() - phrase.size();
            if (from > 0 && matches(tokens, from, phrase)) {
                String name = line.substring(0, tokens.get(from).start()).replaceAll("[\\s,;:(\\-–]+$", "");
                if (!name.isEmpty()) {
                    return new Draft.Ingredient(name, span(line, tokens, from, tokens.size()), null);
                }
            }
        }
        return new Draft.Ingredient(line, null, null);
    }

    private static boolean matches(List<Token> tokens, int from, List<String> phrase) {
        for (int k = 0; k < phrase.size(); k++) {
            if (!tokens.get(from + k).lower().equals(phrase.get(k))) {
                return false;
            }
        }
        return true;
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

    // --- Steps 2 and 3: ingredients found in running text --------------------------------------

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

    private List<Draft.Ingredient> ingredients(String text, List<Token> tokens) {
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
    private static Integer[] durations(String text, List<Sentence> sentences) {
        Integer labelledPrep = labelled(PREP_LABEL, text);
        Integer labelledCook = labelled(COOK_LABEL, text);

        int prepTotal = 0;
        int cookTotal = 0;
        int prepSentences = 0;
        int cookSentences = 0;
        boolean prepVague = false;
        boolean cookVague = false;
        for (Sentence sentence : sentences) {
            String value = sentence.text();
            if (LABEL_LINE.matcher(value).find()) {
                continue;
            }
            Integer amount = amount(value);
            // Marinating, soaking and resting are not preparation or cooking time.
            if (RESTING.matcher(value).find()) {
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
        if (prep == null && prepSentences > 0 && !prepVague) {
            prep = prepTotal;
        }
        Integer cook = labelledCook;
        if (cook == null && cookSentences > 0 && !cookVague) {
            cook = cookTotal;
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

    /** Non-veg if any of the texts names a non-veg word. */
    private String classification(@Nullable String title, @Nullable String ingredients, String method) {
        String text =
                Stream.of(title, ingredients, method).filter(Objects::nonNull).collect(Collectors.joining("\n"));
        List<Token> tokens = tokenize(text);
        for (int i = 0; i < tokens.size(); i++) {
            if (matchAt(text, tokens, i, true) != null) {
                return "NON_VEG";
            }
        }
        return "VEG";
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
}
