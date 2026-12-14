package com.nikhilamin.cooknote.submission.analysis;

import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * What CookNote knows about a Spring AI chat provider, by its {@code spring.ai.model.chat} ID (013
 * research R2, R8, T001). Data only, never provider types: a provider not listed here follows Spring
 * AI's usual {@code spring.ai.<id>.*} naming.
 *
 * @param prefix where the provider's properties start
 * @param starter the Maven artifact that brings it
 * @param displayName the name in the entry form notice
 * @param defaultBaseUrl the provider's own address, or null when its library knows it
 * @param defaultModel the model used when none is configured, or null when one is required
 * @param usesApiKey false when the provider signs in another way
 */
record ChatProvider(
        String prefix,
        String starter,
        String displayName,
        @Nullable String defaultBaseUrl,
        @Nullable String defaultModel,
        boolean usesApiKey) {

    static final String ANTHROPIC = "anthropic";
    static final String OPENAI = "openai";

    private static final Map<String, ChatProvider> KNOWN = Map.of(
            ANTHROPIC,
            known(ANTHROPIC, "Anthropic", "https://api.anthropic.com", "claude-haiku-5-5"),
            // Set even though it is the library's default, which OPENAI_BASE_URL would override.
            OPENAI,
            known(OPENAI, "OpenAI", "https://api.openai.com/v1", null),
            "ollama",
            known("ollama", "Ollama", "http://localhost:11434", null),
            "deepseek",
            known("deepseek", "DeepSeek", null, null),
            "mistral",
            new ChatProvider("spring.ai.mistralai", starterOf("mistral-ai"), "Mistral AI", null, null, true),
            "google-genai",
            new ChatProvider("spring.ai.google.genai", starterOf("google-genai"), "Google", null, null, true),
            "bedrock-converse",
            new ChatProvider(
                    "spring.ai.bedrock.converse", starterOf("bedrock-converse"), "Amazon Bedrock", null, null, false));

    static ChatProvider of(String id) {
        ChatProvider known = KNOWN.get(id);
        return known != null ? known : known(id, capitalised(id), null, null);
    }

    /** The display name of a known provider with this ID, or null. */
    static @Nullable String knownName(String id) {
        ChatProvider known = KNOWN.get(id);
        return known == null ? null : known.displayName();
    }

    static String capitalised(String value) {
        return value.isEmpty() ? value : Character.toUpperCase(value.charAt(0)) + value.substring(1);
    }

    private static ChatProvider known(String id, String displayName, @Nullable String baseUrl, @Nullable String model) {
        return new ChatProvider("spring.ai." + id, starterOf(id), displayName, baseUrl, model, true);
    }

    private static String starterOf(String name) {
        return "spring-ai-starter-model-" + name;
    }
}
