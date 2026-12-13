package com.nikhilamin.cooknote.account;

import static com.nikhilamin.cooknote.admin.AdminTestSupport.auditEntriesFor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.admin.AdminTestSupport;
import com.nikhilamin.cooknote.admin.AdminTestSupport.AuditRow;
import com.nikhilamin.cooknote.audit.AuditLog;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * The opt-in first administrator (ADR-0012; FR-002, FR-003, SC-007). The bootstrap is off at
 * startup in tests, so each case runs it by hand with its own settings.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestcontainer.class)
@ExtendWith(OutputCaptureExtension.class)
class AdminBootstrapIT {

    private static final String PASSWORD = "first-keeper-passphrase-81";

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private PlatformTransactionManager transactions;

    @Autowired
    private UserAccountRepository accounts;

    @Autowired
    private UsernamePolicy usernamePolicy;

    @Autowired
    private PasswordPolicy passwordPolicy;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private AuditLog auditLog;

    @Autowired
    private SecurityEventLog events;

    /** The bootstrap acts only when there is no administrator; other test classes leave some behind. */
    @BeforeEach
    void removeAdministrators() {
        jdbc.update("DELETE FROM user_account WHERE role = 'ADMIN'");
    }

    private void run(boolean enabled, String username, String password) {
        new AdminBootstrap(
                        new AdminBootstrapProperties(enabled, username, password),
                        accounts,
                        usernamePolicy,
                        passwordPolicy,
                        passwordEncoder,
                        auditLog,
                        events,
                        jdbcClient,
                        transactions,
                        java.time.Clock.systemUTC())
                .run(new DefaultApplicationArguments());
    }

    private List<String> administrators() {
        return jdbc.queryForList("SELECT username FROM user_account WHERE role = 'ADMIN'", String.class);
    }

    private int accountCount() {
        return jdbc.queryForObject("SELECT count(*) FROM user_account", Integer.class);
    }

    @Test
    void doesNothingWhileDisabled() {
        int before = accountCount();

        run(false, ApiClient.uniqueUsername("Keeper"), PASSWORD);

        assertThat(accountCount()).isEqualTo(before);
    }

    @Test
    void createsOneAdministratorWhoCanSignIn(CapturedOutput output) {
        String username = ApiClient.uniqueUsername("Keeper");

        run(true, username, PASSWORD);

        assertThat(administrators()).containsExactly(username);
        String hash = jdbc.queryForObject(
                "SELECT password_hash FROM user_account WHERE username = ?", String.class, username);
        assertThat(passwordEncoder.matches(PASSWORD, hash)).isTrue();
        UUID id = AdminTestSupport.idOf(jdbc, username);
        assertThat(auditEntriesFor(jdbc, id))
                .containsExactly(new AuditRow("BOOTSTRAP", null, "ADMIN_CREATED", "ACCOUNT", id, "SUCCESS", null));
        try (ApiClient client = new ApiClient(port)) {
            assertThat(client.login(username, PASSWORD).json().path("role").asString())
                    .isEqualTo("ADMIN");
        }
        assertThat(output.getAll())
                .contains(username)
                .contains("event=ADMIN_BOOTSTRAP outcome=SUCCESS")
                .doesNotContain(PASSWORD)
                .doesNotContain(hash);
    }

    @Test
    void isSkippedWhenAnAdministratorExists(CapturedOutput output) {
        String first = ApiClient.uniqueUsername("Keeper");
        run(true, first, PASSWORD);
        int before = accountCount();

        // Even settings that would be refused are not looked at.
        run(true, ApiClient.uniqueUsername("Keeper"), "short");

        assertThat(accountCount()).isEqualTo(before);
        assertThat(administrators()).containsExactly(first);
        assertThat(output.getAll()).contains("event=ADMIN_BOOTSTRAP outcome=SKIPPED");
    }

    @ParameterizedTest
    @CsvSource(nullValues = "none", textBlock = """
                    none,            first-keeper-passphrase-81, USERNAME
                    '',              first-keeper-passphrase-81, USERNAME
                    keeper_one,      none,                       PASSWORD
                    keeper_one,      '',                         PASSWORD
                    no spaces,       first-keeper-passphrase-81, USERNAME
                    Admin,           first-keeper-passphrase-81, USERNAME
                    keeper_one,      short,                      PASSWORD
                    keeper_one,      baseball,                   PASSWORD
                    keeper_one_long, KEEPER_ONE_LONG,            PASSWORD
                    """)
    void refusesInvalidSettingsNamingTheSetting(String username, String password, String setting) {
        int before = accountCount();

        AdminBootstrapException refused =
                catchThrowableOfType(AdminBootstrapException.class, () -> run(true, username, password));

        assertThat(refused.getSettingName()).isEqualTo("COOKNOTE_ADMIN_BOOTSTRAP_" + setting);
        assertThat(refused.getRule()).isNotBlank();
        if (password != null && !password.isEmpty()) {
            assertThat(refused.getMessage()).doesNotContain(password);
        }
        assertThat(accountCount()).isEqualTo(before);
    }

    @Test
    void refusesATakenUsernameInAnyCase() {
        String taken = ApiClient.uniqueUsername("Taken");
        try (ApiClient client = new ApiClient(port)) {
            assertThat(client.register(taken, PASSWORD).status()).isEqualTo(201);
        }

        AdminBootstrapException refused = catchThrowableOfType(
                AdminBootstrapException.class, () -> run(true, taken.toUpperCase(java.util.Locale.ROOT), PASSWORD));

        assertThat(refused.getSettingName()).isEqualTo("COOKNOTE_ADMIN_BOOTSTRAP_USERNAME");
        assertThat(administrators()).isEmpty();
    }

    @Test
    void twoStartsAtOnceCreateOneAdministrator() {
        CountDownLatch start = new CountDownLatch(1);
        List<CompletableFuture<Void>> starts = List.of("One", "Two").stream()
                .map(name -> CompletableFuture.runAsync(() -> {
                    try {
                        start.await();
                    } catch (InterruptedException ex) {
                        throw new IllegalStateException(ex);
                    }
                    run(true, ApiClient.uniqueUsername(name), PASSWORD);
                }))
                .toList();

        start.countDown();
        starts.forEach(CompletableFuture::join);

        assertThat(administrators()).hasSize(1);
    }
}
