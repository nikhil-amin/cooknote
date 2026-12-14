package com.nikhilamin.cooknote.submission.analysis;

import java.time.Duration;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.convert.DurationStyle;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.util.StringUtils;

/**
 * Passes CookNote's four {@code .env} settings to whichever Spring AI provider is chosen (013
 * research R2, contracts/configuration.md), before any auto-configuration runs. The values have the
 * lowest precedence, so a {@code spring.ai.*} value the owner sets directly always wins. It also
 * turns retries off and sets the timeout, so that one attempt is one call.
 */
public class AnalyzerDefaults implements EnvironmentPostProcessor, Ordered {

    static final String SOURCE = "cooknoteAnalyzerDefaults";
    static final String PROVIDER_PROPERTY = "spring.ai.model.chat";

    /** Spring AI's selector for "no chat model": AI analysis is not set up (014 research R1). */
    static final String NOT_CONFIGURED = "none";

    /** Set when the removed value {@code fake} was given, so that startup can say so. */
    public static final String REMOVED_FAKE_PROPERTY = "cooknote.ai.removed-fake";

    /** Stands for "no key": OpenAI's client will not start without one, and no real key is used. */
    static final String NO_KEY = "unused";

    static final Pattern PROVIDER_ID = Pattern.compile("[a-z0-9-]{1,50}");

    private static final Duration MARGIN = Duration.ofSeconds(2);
    private static final Duration MINIMUM = Duration.ofSeconds(5);

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        String configured = environment.getProperty(PROVIDER_PROPERTY, "");
        String id = configured.strip().toLowerCase(Locale.ROOT);
        Map<String, Object> selected = new HashMap<>();
        if (id.equals("claude")) {
            // The name feature 012 used.
            id = ChatProvider.ANTHROPIC;
        } else if (id.equals("fake")) {
            // Old .env files still start (014 FR-002).
            selected.put(REMOVED_FAKE_PROPERTY, "true");
            id = NOT_CONFIGURED;
        } else if (id.isEmpty()) {
            // Unset would make every starter on the classpath build its client.
            id = NOT_CONFIGURED;
        }
        if (!id.equals(configured)) {
            selected.put(PROVIDER_PROPERTY, id);
        }
        if (!selected.isEmpty()) {
            environment.getPropertySources().addFirst(new MapPropertySource("cooknoteAnalyzerId", selected));
        }
        if (!id.equals(NOT_CONFIGURED) && PROVIDER_ID.matcher(id).matches()) {
            addDefaults(environment, id);
        }
    }

    private static void addDefaults(ConfigurableEnvironment environment, String id) {
        ChatProvider provider = ChatProvider.of(id);
        String prefix = provider.prefix();
        Map<String, Object> defaults = new HashMap<>();
        put(defaults, prefix + ".chat.model", setting(environment, "COOKNOTE_AI_MODEL", provider.defaultModel()));
        put(defaults, prefix + ".base-url", setting(environment, "COOKNOTE_AI_BASE_URL", provider.defaultBaseUrl()));
        put(defaults, prefix + ".api-key", apiKey(environment, id));

        defaults.put(prefix + ".max-retries", "0");
        defaults.put(prefix + ".chat.max-retries", "0");
        // Spring AI's "max-attempts" counts retries.
        defaults.put("spring.ai.retry.max-attempts", "0");

        String timeout = providerTimeout(environment);
        if (timeout != null) {
            defaults.put(prefix + ".timeout", timeout);
            if (!id.equals(ChatProvider.ANTHROPIC) && !id.equals(ChatProvider.OPENAI)) {
                // Providers without their own setting use Spring's HTTP client.
                defaults.put("spring.http.clients.read-timeout", timeout);
            }
        }
        environment.getPropertySources().addLast(new MapPropertySource(SOURCE, defaults));

        // Read back what is in force, which may be the owner's own value, for AiProperties to check.
        Map<String, Object> connection = new HashMap<>();
        put(connection, "cooknote.ai.connection.model", environment.getProperty(prefix + ".chat.model"));
        put(
                connection,
                "cooknote.ai.connection.base-url",
                environment.getProperty(prefix + ".chat.base-url", environment.getProperty(prefix + ".base-url", "")));
        put(
                connection,
                "cooknote.ai.connection.api-key",
                environment.getProperty(prefix + ".chat.api-key", environment.getProperty(prefix + ".api-key", "")));
        environment.getPropertySources().addLast(new MapPropertySource(SOURCE + "InForce", connection));
    }

    private static @Nullable String apiKey(ConfigurableEnvironment environment, String id) {
        String key = usableKey(environment.getProperty("COOKNOTE_AI_API_KEY"));
        if (key == null && id.equals(ChatProvider.ANTHROPIC)) {
            key = usableKey(environment.getProperty("ANTHROPIC_API_KEY"));
        }
        if (key != null) {
            return key;
        }
        // Also keeps a key in the machine's environment from going to another server.
        return id.equals(ChatProvider.ANTHROPIC) || id.equals(ChatProvider.OPENAI) ? NO_KEY : null;
    }

    private static @Nullable String usableKey(@Nullable String key) {
        return key == null || key.isBlank() || key.equals("change-me") ? null : key;
    }

    private static @Nullable String setting(
            ConfigurableEnvironment environment, String name, @Nullable String fallback) {
        String value = environment.getProperty(name);
        return StringUtils.hasText(value) ? value.strip() : fallback;
    }

    /** Just inside the worker's own timeout, so the provider gives up first. */
    private static @Nullable String providerTimeout(ConfigurableEnvironment environment) {
        String analysis = environment.getProperty("cooknote.analysis.timeout");
        if (!StringUtils.hasText(analysis)) {
            return null;
        }
        Duration timeout;
        try {
            timeout = DurationStyle.detectAndParse(analysis).minus(MARGIN);
        } catch (IllegalArgumentException ex) {
            // Binding the analysis settings reports it by name.
            return null;
        }
        return (timeout.compareTo(MINIMUM) < 0 ? MINIMUM : timeout).toMillis() + "ms";
    }

    private static void put(Map<String, Object> values, String name, @Nullable String value) {
        if (StringUtils.hasText(value)) {
            values.put(name, value);
        }
    }

    /** After the configuration files, the .env import included, have been read. */
    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }
}
