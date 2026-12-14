package com.nikhilamin.cooknote.submission.analysis.eval;

import com.nikhilamin.cooknote.submission.analysis.AiProperties;
import com.nikhilamin.cooknote.submission.analysis.ChatModelAnalyzerConfiguration;
import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Import;

/**
 * Only the live analyzer, set up as the app sets it up: the same {@code application.yaml}, settings
 * and Spring AI auto-configuration, with no database and no web server (013 research R11).
 */
public final class EvaluationContext {

    /** Deliberately not a {@code @Configuration}, so the application's component scan never sees it. */
    @EnableAutoConfiguration(exclude = DataSourceAutoConfiguration.class)
    @EnableConfigurationProperties(AiProperties.class)
    @Import(ChatModelAnalyzerConfiguration.class)
    static class Analyzer {}

    private EvaluationContext() {}

    /**
     * @param profile {@code test} in the normal run; anything else also reads the root {@code .env}
     * @throws IllegalStateException when no analyzer is configured: there is nothing to evaluate
     */
    public static ConfigurableApplicationContext start(String profile, String... settings) {
        List<String> arguments = new ArrayList<>(List.of(
                "--spring.profiles.active=" + profile,
                // What is evaluated is what the settings name, never the tests' simulated provider.
                "--cooknote.test.simulated-provider=false",
                // Not used, but every start of the application checks that it is there.
                "--cooknote.database.password=not-used-by-the-evaluation"));
        arguments.addAll(Arrays.asList(settings));
        ConfigurableApplicationContext context = new SpringApplicationBuilder(Analyzer.class)
                .web(WebApplicationType.NONE)
                .run(arguments.toArray(String[]::new));
        if (!context.getBean(AiProperties.class).configured()) {
            context.close();
            throw new IllegalStateException(
                    "There is nothing to evaluate: set COOKNOTE_ANALYZER to the provider. Nothing was sent.");
        }
        return context;
    }

    /** What was evaluated. The host only: an address can carry a path or credentials, and no key. */
    public static String header(AiProperties ai) {
        String baseUrl = ai.connection().baseUrl();
        String host = baseUrl == null ? "provider default" : URI.create(baseUrl).getHost();
        return "Provider: %s. Model: %s. Host: %s. Prices per million tokens: US$%s in, US$%s out. Native schema: %s."
                .formatted(
                        ai.provider(),
                        ai.model(),
                        host,
                        ai.inputPricePerMtok().toPlainString(),
                        ai.outputPricePerMtok().toPlainString(),
                        ai.nativeSchema() ? "yes" : "no");
    }
}
