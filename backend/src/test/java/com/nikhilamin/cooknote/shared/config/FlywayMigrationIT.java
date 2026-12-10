package com.nikhilamin.cooknote.shared.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
@Import(PostgresTestcontainer.class)
class FlywayMigrationIT {

    private static final String INSERT_ACCOUNT = """
            INSERT INTO user_account (id, username, password_hash, role, created_at)
            VALUES (gen_random_uuid(), ?, '{argon2}not-a-real-hash', ?, now())
            """;

    @Autowired
    private Flyway flyway;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @AfterEach
    void cleanUp() {
        jdbcTemplate.update("DELETE FROM user_account WHERE username IN ('Cook_Book', 'cook_book', 'Role_Test')");
    }

    @Test
    void schemaIsAtVersion3() {
        assertThat(flyway.info().current()).isNotNull();
        assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("3");
    }

    @Test
    void historyHasThreeSuccessfulMigrations() {
        Integer total = jdbcTemplate.queryForObject("SELECT count(*) FROM flyway_schema_history", Integer.class);
        Integer successful =
                jdbcTemplate.queryForObject("SELECT count(*) FROM flyway_schema_history WHERE success", Integer.class);

        assertThat(total).isEqualTo(3);
        assertThat(successful).isEqualTo(3);
    }

    @Test
    void createsTheAccountAndSessionTablesOnly() {
        List<String> tables = jdbcTemplate.queryForList("""
                SELECT table_name FROM information_schema.tables
                WHERE table_schema = 'public' AND table_name <> 'flyway_schema_history'
                ORDER BY table_name
                """, String.class);

        assertThat(tables).containsExactly("spring_session", "spring_session_attributes", "user_account");
    }

    @Test
    void usernameIndexIsUniqueOnLowercase() {
        String definition = jdbcTemplate.queryForObject(
                "SELECT indexdef FROM pg_indexes WHERE indexname = 'user_account_username_lower_uq'", String.class);

        assertThat(definition).startsWith("CREATE UNIQUE INDEX").contains("lower((username)::text)");
    }

    @Test
    void usernamesAreUniqueIgnoringCase() {
        jdbcTemplate.update(INSERT_ACCOUNT, "Cook_Book", "USER");

        assertThatThrownBy(() -> jdbcTemplate.update(INSERT_ACCOUNT, "cook_book", "USER"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("user_account_username_lower_uq");
    }

    @Test
    void usernameFormatIsChecked() {
        assertThatThrownBy(() -> jdbcTemplate.update(INSERT_ACCOUNT, "a b", "USER"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("user_account_username_format_ck");
    }

    @Test
    void onlyTheUserRoleIsAllowed() {
        assertThatThrownBy(() -> jdbcTemplate.update(INSERT_ACCOUNT, "Role_Test", "ADMIN"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("user_account_role_ck");
    }
}
