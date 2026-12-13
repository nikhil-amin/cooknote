package com.nikhilamin.cooknote.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.admin.AdminTestSupport;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/**
 * No audit entry, no action (FR-020). Here, with the package-private repository it replaces, and
 * in its own class so the spy affects no other test.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestcontainer.class)
class AdminSignInAuditFailureIT {

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @MockitoSpyBean
    private AuditRepository repository;

    @Test
    void anAdministratorIsNotSignedInWhenTheEntryCannotBeWritten() {
        String username = AdminTestSupport.insertAdmin(jdbc, passwordEncoder, "Unrecorded");
        UUID id = AdminTestSupport.idOf(jdbc, username);
        doThrow(new DataAccessResourceFailureException("audit table unavailable"))
                .when(repository)
                .insert(any(), any(), any(), any(), any(), any(), any(), any(), any());

        try (ApiClient client = new ApiClient(port)) {
            Response response = client.login(username, AdminTestSupport.PASSWORD);

            assertThat(response.status()).isEqualTo(500);
            assertThat(client.sessionCookie()).isEmpty();
            assertThat(jdbc.queryForObject(
                            "SELECT count(*) FROM spring_session WHERE principal_name = ?",
                            Integer.class,
                            id.toString()))
                    .isZero();
        }
    }
}
