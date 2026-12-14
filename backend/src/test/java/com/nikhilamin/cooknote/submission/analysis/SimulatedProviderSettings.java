package com.nikhilamin.cooknote.submission.analysis;

import java.util.Map;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * Test only (014 research R7): with {@code cooknote.test.simulated-provider=true}, which the {@code
 * test} profile sets, the analyzer is the real live one pointed at one simulated provider for the
 * whole test JVM. These values come first, so nothing in the developer's environment can send a test
 * to a real service. Listed in {@code src/test/resources/META-INF/spring.factories}.
 */
public class SimulatedProviderSettings implements EnvironmentPostProcessor, Ordered {

    static final String SWITCH = "cooknote.test.simulated-provider";

    /** Started on first use and shared by every test context, so Spring's context cache still works. */
    private static final class Server {
        static final StubOpenAiServer INSTANCE = start();

        private static StubOpenAiServer start() {
            var server = new StubOpenAiServer();
            Runtime.getRuntime().addShutdownHook(new Thread(server::close));
            return server;
        }
    }

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        if (!environment.getProperty(SWITCH, Boolean.class, false)) {
            return;
        }
        environment
                .getPropertySources()
                .addFirst(new MapPropertySource(
                        "cooknoteSimulatedProvider",
                        Map.of(
                                AnalyzerDefaults.PROVIDER_PROPERTY,
                                "openai",
                                "COOKNOTE_AI_BASE_URL",
                                Server.INSTANCE.baseUrl(),
                                "COOKNOTE_AI_MODEL",
                                "simulated",
                                "COOKNOTE_AI_API_KEY",
                                StubOpenAiServer.KEY,
                                // The environment may hold these for the developer's own provider.
                                "COOKNOTE_AI_LOCAL",
                                "true",
                                "COOKNOTE_AI_PROVIDER_NAME",
                                "",
                                "COOKNOTE_AI_INPUT_PRICE_PER_MTOK",
                                "",
                                "COOKNOTE_AI_OUTPUT_PRICE_PER_MTOK",
                                "")));
    }

    /** Just before {@link AnalyzerDefaults}, which reads these, and after the configuration files. */
    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE - 1;
    }
}
