package com.nikhilamin.cooknote.account;

import com.nikhilamin.cooknote.account.SecurityEventLog.Event;
import com.nikhilamin.cooknote.account.SecurityEventLog.Outcome;
import com.nikhilamin.cooknote.audit.AuditAction;
import com.nikhilamin.cooknote.audit.AuditActorKind;
import com.nikhilamin.cooknote.audit.AuditLog;
import com.nikhilamin.cooknote.audit.AuditTargetType;
import com.nikhilamin.cooknote.shared.web.FieldError;
import java.time.Clock;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Creates the first administrator at startup, only when asked to (ADR-0012; 009 research R12). It
 * does nothing once any administrator exists. The account, its audit entry and the check are one
 * transaction behind a database lock, so two starts at once cannot create two.
 */
@Component
public class AdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    /** Names the advisory lock of this task; any constant no other code locks. */
    private static final long LOCK_KEY = 0x434F4F4B41444DL;

    private static final String USERNAME_SETTING = "COOKNOTE_ADMIN_BOOTSTRAP_USERNAME";
    private static final String PASSWORD_SETTING = "COOKNOTE_ADMIN_BOOTSTRAP_PASSWORD";

    private final AdminBootstrapProperties properties;
    private final UserAccountRepository accounts;
    private final UsernamePolicy usernamePolicy;
    private final PasswordPolicy passwordPolicy;
    private final PasswordEncoder passwordEncoder;
    private final AuditLog auditLog;
    private final SecurityEventLog events;
    private final JdbcClient jdbc;
    private final TransactionTemplate transaction;
    private final Clock clock;

    public AdminBootstrap(
            AdminBootstrapProperties properties,
            UserAccountRepository accounts,
            UsernamePolicy usernamePolicy,
            PasswordPolicy passwordPolicy,
            PasswordEncoder passwordEncoder,
            AuditLog auditLog,
            SecurityEventLog events,
            JdbcClient jdbc,
            PlatformTransactionManager transactionManager,
            Clock clock) {
        this.properties = properties;
        this.accounts = accounts;
        this.usernamePolicy = usernamePolicy;
        this.passwordPolicy = passwordPolicy;
        this.passwordEncoder = passwordEncoder;
        this.auditLog = auditLog;
        this.events = events;
        this.jdbc = jdbc;
        this.clock = clock;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!properties.enabled()) {
            return;
        }
        UUID created = transaction.execute(status -> create());
        if (created == null) {
            events.record(Event.ADMIN_BOOTSTRAP, Outcome.SKIPPED, null);
            log.info("Admin bootstrap skipped: an administrator exists.");
        } else {
            events.record(Event.ADMIN_BOOTSTRAP, Outcome.SUCCESS, created);
            log.info(
                    "Admin bootstrap created administrator {}. Now disable it and clear the password.",
                    properties.username());
        }
    }

    /** The new account's ID, or null if there is already an administrator. */
    private @Nullable UUID create() {
        // Held until this transaction ends: a second start waits here, then sees the first's account.
        jdbc.sql("SELECT pg_advisory_xact_lock(:key)")
                .param("key", LOCK_KEY)
                .query((rs, n) -> 0)
                .single();
        if (accounts.existsByRole(UserAccount.ROLE_ADMIN)) {
            return null;
        }

        String username = required(USERNAME_SETTING, properties.username());
        String password = required(PASSWORD_SETTING, properties.password());
        usernamePolicy.validate("username", username).stream()
                .findFirst()
                .ifPresent(error -> refuse(USERNAME_SETTING, error.message()));
        if (usernamePolicy.isReserved(username)) {
            refuse(USERNAME_SETTING, "This username is reserved.");
        }
        if (accounts.existsByUsernameIgnoreCase(username)) {
            refuse(USERNAME_SETTING, "This username is already taken.");
        }
        passwordPolicy
                .validate("password", password, username)
                .map(FieldError::message)
                .ifPresent(rule -> refuse(PASSWORD_SETTING, rule));

        UserAccount account = UserAccount.newAdmin(username, passwordEncoder.encode(password), clock.instant());
        accounts.saveAndFlush(account);
        auditLog.record(
                AuditActorKind.BOOTSTRAP, null, AuditAction.ADMIN_CREATED, AuditTargetType.ACCOUNT, account.getId());
        return account.getId();
    }

    private String required(String setting, @Nullable String value) {
        if (value == null || value.isEmpty()) {
            refuse(setting, "A value is required while the bootstrap is enabled.");
        }
        return value;
    }

    private void refuse(String setting, String rule) {
        events.record(Event.ADMIN_BOOTSTRAP, Outcome.REJECTED, null);
        throw new AdminBootstrapException(setting, rule);
    }
}
