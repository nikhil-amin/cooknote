package com.nikhilamin.cooknote.submission.analysis;

import java.math.BigDecimal;
import java.net.URI;
import java.util.Locale;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The AI settings (013 contracts/configuration.md, research R8). Startup fails with a message naming
 * the setting if a value is wrong or missing; the key itself is never part of a message.
 *
 * @param provider a Spring AI chat model ID, or {@code none} (default) when AI analysis is not set
 *     up, from {@code spring.ai.model.chat}
 * @param providerName the name in the entry form notice; worked out when not set
 * @param local whether the model runs on this machine or network; worked out when not set
 * @param maxOutputTokens the most tokens one answer may have, for Anthropic and for estimates
 * @param inputPricePerMtok US dollars per million input tokens, for the estimate
 * @param outputPricePerMtok US dollars per million output tokens, for the estimate
 * @param monthlyBudgetUsd analysis stops when the month's estimate reaches it
 * @param dailyAttemptsPerUser analyses one user may start in any 24 hours
 * @param nativeSchema whether the output schema is also given to the provider itself
 * @param connection what is in force for the live provider, filled in by {@link AnalyzerDefaults}
 */
@ConfigurationProperties("cooknote.ai")
public record AiProperties(
        String provider,
        @Nullable String providerName,
        @Nullable Boolean local,
        int maxOutputTokens,
        @Nullable BigDecimal inputPricePerMtok,
        @Nullable BigDecimal outputPricePerMtok,
        BigDecimal monthlyBudgetUsd,
        int dailyAttemptsPerUser,
        @Nullable Boolean nativeSchema,
        @Nullable Connection connection) {

    /** The model, address and key the chosen provider will use. */
    public record Connection(
            @Nullable String model,
            @Nullable String baseUrl,
            @Nullable String apiKey) {
        @Override
        public String toString() {
            return "Connection[model=" + model + "]";
        }
    }

    private static final Connection NO_CONNECTION = new Connection(null, null, null);
    private static final int MODEL_MAX = 100;
    private static final BigDecimal PRICE_MAX = new BigDecimal("999999.9999");
    private static final BigDecimal ANTHROPIC_INPUT_PRICE = new BigDecimal("0.10");
    private static final BigDecimal ANTHROPIC_OUTPUT_PRICE = new BigDecimal("0.50");
    private static final Pattern NAME = Pattern.compile("[\\p{L}\\p{N} .&()-]{1,50}");
    private static final Pattern IPV4 = Pattern.compile("(\\d{1,3})\\.(\\d{1,3})\\.\\d{1,3}\\.\\d{1,3}");

    public AiProperties {
        if (provider == null || !AnalyzerDefaults.PROVIDER_ID.matcher(provider).matches()) {
            throw new IllegalArgumentException(
                    "COOKNOTE_ANALYZER must be empty or a provider ID such as openai or anthropic.");
        }
        boolean live = !AnalyzerDefaults.NOT_CONFIGURED.equals(provider);
        connection = connection == null ? NO_CONNECTION : connection;
        ChatProvider known = ChatProvider.of(provider);
        String model = connection.model();
        if (live && (model == null || model.isBlank())) {
            throw new IllegalArgumentException("Set COOKNOTE_AI_MODEL to the model name your provider uses.");
        }
        if (model != null && model.length() > MODEL_MAX) {
            throw new IllegalArgumentException(
                    "COOKNOTE_AI_MODEL must be a model name of at most " + MODEL_MAX + " characters.");
        }
        String host = live ? host(connection.baseUrl()) : null;
        local = live && (local != null ? local : isLocal(host));
        String key = connection.apiKey();
        if (live
                && !local
                && known.usesApiKey()
                && (key == null || key.isBlank() || key.equals("change-me") || key.equals(AnalyzerDefaults.NO_KEY))) {
            throw new IllegalArgumentException(provider + " needs an API key: set COOKNOTE_AI_API_KEY in .env.");
        }
        providerName = providerName == null || providerName.isBlank()
                ? derivedName(provider, known, connection.baseUrl(), host)
                : providerName.strip();
        if (!NAME.matcher(providerName).matches()) {
            throw new IllegalArgumentException(
                    "COOKNOTE_AI_PROVIDER_NAME must be at most 50 letters, digits, spaces or .-&().");
        }
        boolean anthropic = ChatProvider.ANTHROPIC.equals(provider);
        inputPricePerMtok = price(
                inputPricePerMtok,
                anthropic ? ANTHROPIC_INPUT_PRICE : BigDecimal.ZERO,
                "COOKNOTE_AI_INPUT_PRICE_PER_MTOK");
        outputPricePerMtok = price(
                outputPricePerMtok,
                anthropic ? ANTHROPIC_OUTPUT_PRICE : BigDecimal.ZERO,
                "COOKNOTE_AI_OUTPUT_PRICE_PER_MTOK");
        nativeSchema = nativeSchema == null || nativeSchema;
        if (maxOutputTokens < 256 || maxOutputTokens > 16_000) {
            throw new IllegalArgumentException("COOKNOTE_AI_MAX_OUTPUT_TOKENS must be from 256 to 16000.");
        }
        if (monthlyBudgetUsd == null || monthlyBudgetUsd.signum() < 0) {
            throw new IllegalArgumentException("COOKNOTE_AI_MONTHLY_BUDGET_USD must be 0 or more.");
        }
        if (dailyAttemptsPerUser < 1) {
            throw new IllegalArgumentException("COOKNOTE_AI_DAILY_ATTEMPTS_PER_USER must be 1 or more.");
        }
    }

    private static BigDecimal price(@Nullable BigDecimal price, BigDecimal fallback, String setting) {
        if (price == null) {
            return fallback;
        }
        if (price.signum() < 0
                || price.compareTo(PRICE_MAX) > 0
                || price.stripTrailingZeros().scale() > 4) {
            throw new IllegalArgumentException(
                    setting + " must be from 0 to " + PRICE_MAX + " with at most 4 decimal places.");
        }
        return price;
    }

    /** The host of an address, lower case and without brackets; only parsed, never looked up. */
    private static @Nullable String host(@Nullable String baseUrl) {
        if (baseUrl == null || baseUrl.isBlank()) {
            return null;
        }
        String host;
        try {
            host = URI.create(baseUrl.strip()).getHost();
        } catch (IllegalArgumentException ex) {
            host = null;
        }
        if (host == null) {
            // Never quoted: an address can carry credentials.
            throw new IllegalArgumentException("COOKNOTE_AI_BASE_URL must be a full address such as https://host/v1.");
        }
        host = host.toLowerCase(Locale.ROOT);
        return host.startsWith("[") ? host.substring(1, host.length() - 1) : host;
    }

    private static boolean isLocal(@Nullable String host) {
        if (host == null) {
            return false;
        }
        if (host.equals("localhost") || host.equals("::1") || host.endsWith(".local")) {
            return true;
        }
        var address = IPV4.matcher(host);
        if (!address.matches()) {
            return false;
        }
        int first = Integer.parseInt(address.group(1));
        int second = Integer.parseInt(address.group(2));
        return first == 127
                || first == 10
                || (first == 172 && second >= 16 && second <= 31)
                || (first == 192 && second == 168);
    }

    /** The main part of the host of an address the owner gave, else a name for the provider ID. */
    private static String derivedName(
            String id, ChatProvider provider, @Nullable String baseUrl, @Nullable String host) {
        if (host == null
                || baseUrl.strip().equals(provider.defaultBaseUrl())
                || IPV4.matcher(host).matches()
                || host.contains(":")) {
            return shortened(provider.displayName());
        }
        String[] labels = host.split("\\.");
        String label = labels[Math.max(0, labels.length - 2)];
        String knownName = ChatProvider.knownName(label);
        return shortened(knownName != null ? knownName : ChatProvider.capitalised(label));
    }

    private static String shortened(String name) {
        return name.length() <= 50 ? name : name.substring(0, 50);
    }

    /** Whether a model is set up to analyse recipes. Without one, entries wait (014 FR-003). */
    public boolean configured() {
        return !AnalyzerDefaults.NOT_CONFIGURED.equals(provider);
    }

    /** The configured model; null when AI analysis is not set up. */
    public @Nullable String model() {
        return connection.model();
    }

    @Override
    public String toString() {
        return "AiProperties[provider=" + provider + ", model=" + model() + "]";
    }
}
