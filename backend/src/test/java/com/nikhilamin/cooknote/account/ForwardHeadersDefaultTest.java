package com.nikhilamin.cooknote.account;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;

/**
 * The application reads the proxy-header setting from SERVER_FORWARD_HEADERS_STRATEGY and does not
 * trust forwarding headers unless that is set (local runs and tests keep the connection's address).
 */
class ForwardHeadersDefaultTest {

    private static final String PROPERTY = "server.forward-headers-strategy";

    @Test
    void forwardingHeadersAreNotTrustedByDefault() throws IOException {
        assertThat(resolve(java.util.Map.of())).isEqualTo("none");
    }

    @Test
    void theEnvironmentVariableSwitchesItOn() throws IOException {
        assertThat(resolve(java.util.Map.of("SERVER_FORWARD_HEADERS_STRATEGY", "native")))
                .isEqualTo("native");
    }

    private static String resolve(java.util.Map<String, Object> environmentVariables) throws IOException {
        StandardEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().addFirst(new MapPropertySource("variables", environmentVariables));
        for (PropertySource<?> source :
                new YamlPropertySourceLoader().load("application", new ClassPathResource("application.yaml"))) {
            environment.getPropertySources().addLast(source);
        }
        return environment.getProperty(PROPERTY);
    }
}
