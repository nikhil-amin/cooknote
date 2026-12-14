package com.nikhilamin.cooknote.submission;

import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.admin.AdminTestSupport;
import com.nikhilamin.cooknote.submission.analysis.StubAnthropicServer;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

/** 012 contracts/submissions-api.md, "GET /api/v1/submissions/settings". */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestcontainer.class)
class SubmissionSettingsIT {

    private static final String SETTINGS = "/api/v1/submissions/settings";

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void aUserReadsTheLimitAndThatTheSimulatedModelIsLocal() {
        try (ApiClient client = SubmissionTestSupport.newUser(port, "Settings")) {
            Response response = client.get(SETTINGS);

            assertThat(response.status()).as(response.body()).isEqualTo(200);
            assertThat(response.json().size()).isEqualTo(4);
            assertThat(response.json().path("aiConfigured").asBoolean()).isTrue();
            assertThat(response.json().path("maxEntryCharacters").asInt()).isEqualTo(12_000);
            assertThat(response.json().path("aiProvider").isNull()).isTrue();
            assertThat(response.json().path("aiLocal").asBoolean()).isTrue();
        }
    }

    @ParameterizedTest
    @CsvSource({
        "openai, https://api.groq.com/openai/v1, Groq, false",
        "anthropic, '', Anthropic, false",
        "openai, http://localhost:11434/v1, , true"
    })
    void aLiveProviderIsNamedOrSaidToBeLocal(String provider, String address, String name, boolean local) {
        // The poller is off in tests and nothing is submitted, so nothing is sent anywhere.
        try (ConfigurableApplicationContext app = StubAnthropicServer.startApplication(List.of(
                        "--spring.ai.model.chat=" + provider,
                        "--COOKNOTE_AI_MODEL=a-model",
                        "--COOKNOTE_AI_BASE_URL=" + address,
                        "--COOKNOTE_AI_API_KEY=sk-test-not-a-real-key",
                        "--cooknote.ai.provider-name="));
                ApiClient client = SubmissionTestSupport.newUser(
                        Integer.parseInt(app.getEnvironment().getRequiredProperty("local.server.port")), "Named")) {
            var json = client.get(SETTINGS).json();

            assertThat(
                            json.path("aiProvider").isNull()
                                    ? null
                                    : json.path("aiProvider").asString())
                    .isEqualTo(name);
            assertThat(json.path("aiConfigured").asBoolean()).isTrue();
            assertThat(json.path("aiLocal").asBoolean()).isEqualTo(local);
        }
    }

    @Test
    void onlyUsersMayReadThem() {
        try (ApiClient anonymous = new ApiClient(port);
                ApiClient admin = AdminTestSupport.newAdmin(port, jdbc, passwordEncoder, "NoSettings")) {
            assertThat(anonymous.get(SETTINGS).status()).isEqualTo(401);
            assertThat(admin.get(SETTINGS).status()).isEqualTo(403);
        }
    }
}
