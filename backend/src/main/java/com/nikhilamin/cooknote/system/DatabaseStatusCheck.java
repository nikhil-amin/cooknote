package com.nikhilamin.cooknote.system;

import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Bounded-timeout database connectivity probe. Connection acquisition is limited by the Hikari
 * connection timeout (2 s) and the query by a 2-second statement timeout.
 */
@Component
public class DatabaseStatusCheck {

    private static final Logger log = LoggerFactory.getLogger(DatabaseStatusCheck.class);
    private static final int QUERY_TIMEOUT_SECONDS = 2;

    private final JdbcTemplate jdbcTemplate;

    public DatabaseStatusCheck(DataSource dataSource) {
        this.jdbcTemplate = new JdbcTemplate(dataSource);
        this.jdbcTemplate.setQueryTimeout(QUERY_TIMEOUT_SECONDS);
    }

    /** Returns {@code true} if {@code SELECT 1} succeeds in time. Never throws. */
    public boolean isDatabaseUp() {
        try {
            Integer result = jdbcTemplate.queryForObject("SELECT 1", Integer.class);
            return Integer.valueOf(1).equals(result);
        } catch (RuntimeException ex) {
            // Exception type only: messages can contain connection details.
            log.debug("Database status check failed: {}", ex.getClass().getSimpleName());
            return false;
        }
    }
}
