package com.nikhilamin.cooknote.submission;

import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.admin.AdminTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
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
    void aUserReadsTheLimitAndThatNoProviderIsUsed() {
        try (ApiClient client = SubmissionTestSupport.newUser(port, "Settings")) {
            Response response = client.get(SETTINGS);

            assertThat(response.status()).as(response.body()).isEqualTo(200);
            assertThat(response.json().size()).isEqualTo(2);
            assertThat(response.json().path("maxEntryCharacters").asInt()).isEqualTo(12_000);
            assertThat(response.json().path("aiProvider").isNull()).isTrue();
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
