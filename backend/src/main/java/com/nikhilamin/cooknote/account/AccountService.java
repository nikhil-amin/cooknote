package com.nikhilamin.cooknote.account;

import com.nikhilamin.cooknote.account.AccountErrors.AccountChangedConcurrentlyException;
import com.nikhilamin.cooknote.account.AccountErrors.CurrentPasswordIncorrectException;
import com.nikhilamin.cooknote.account.AccountErrors.NotAuthenticatedException;
import com.nikhilamin.cooknote.account.AccountErrors.UsernameUnavailableException;
import com.nikhilamin.cooknote.account.AccountErrors.ValidationFailedException;
import com.nikhilamin.cooknote.account.SecurityEventLog.Event;
import com.nikhilamin.cooknote.account.SecurityEventLog.Outcome;
import com.nikhilamin.cooknote.account.dto.AccountResponse;
import com.nikhilamin.cooknote.audit.AuditAction;
import com.nikhilamin.cooknote.audit.AuditActorKind;
import com.nikhilamin.cooknote.audit.AuditLog;
import com.nikhilamin.cooknote.shared.web.FieldError;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Account use cases. Every method that changes an account acts on the signed-in account identified
 * by its internal ID; no caller can name another account (FR-025).
 */
@Service
public class AccountService {

    static final String USERNAME_INDEX = "user_account_username_lower_uq";

    private final UserAccountRepository accounts;
    private final UsernamePolicy usernamePolicy;
    private final PasswordPolicy passwordPolicy;
    private final PasswordEncoder passwordEncoder;
    private final AccountSessions accountSessions;
    private final SecurityEventLog events;
    private final ApplicationEventPublisher publisher;
    private final AuditLog auditLog;
    private final Clock clock;

    public AccountService(
            UserAccountRepository accounts,
            UsernamePolicy usernamePolicy,
            PasswordPolicy passwordPolicy,
            PasswordEncoder passwordEncoder,
            AccountSessions accountSessions,
            SecurityEventLog events,
            ApplicationEventPublisher publisher,
            AuditLog auditLog,
            Clock clock) {
        this.accounts = accounts;
        this.usernamePolicy = usernamePolicy;
        this.passwordPolicy = passwordPolicy;
        this.passwordEncoder = passwordEncoder;
        this.accountSessions = accountSessions;
        this.events = events;
        this.publisher = publisher;
        this.auditLog = auditLog;
        this.clock = clock;
    }

    /** The signed-in account as the API shows it, or empty if it no longer exists. */
    @Transactional(readOnly = true)
    public Optional<AccountResponse> currentAccount(UUID userId) {
        return accounts.findById(userId).map(account -> new AccountResponse(account.getUsername(), account.getRole()));
    }

    /** Audits an administrator's sign-in (009 FR-018). */
    @Transactional
    public void recordAdminSignIn(UUID adminId) {
        auditLog.record(AuditActorKind.ADMIN, adminId, AuditAction.SIGN_IN, null, null);
    }

    /** Audits an administrator's sign-out (009 FR-018). */
    @Transactional
    public void recordAdminSignOut(UUID adminId) {
        auditLog.record(AuditActorKind.ADMIN, adminId, AuditAction.SIGN_OUT, null, null);
    }

    /**
     * Creates a USER account (FR-001, FR-003). Every field problem is reported together; a reserved
     * or taken name is 409. The unique index decides a race between two registrations (SC-006).
     */
    @Transactional
    public UserAccount register(String username, String password, String passwordConfirmation) {
        List<FieldError> errors = new ArrayList<>(usernamePolicy.validate("username", username));
        passwordPolicy.validate("password", password, username).ifPresent(errors::add);
        passwordPolicy
                .confirmation("passwordConfirmation", password, passwordConfirmation)
                .ifPresent(errors::add);
        if (!errors.isEmpty()) {
            events.record(Event.REGISTER, Outcome.REJECTED, null);
            throw new ValidationFailedException(errors);
        }
        if (usernamePolicy.isReserved(username) || accounts.existsByUsernameIgnoreCase(username)) {
            events.record(Event.REGISTER, Outcome.REJECTED, null);
            throw new UsernameUnavailableException();
        }

        UserAccount account = UserAccount.newUser(username, passwordEncoder.encode(password), clock.instant());
        try {
            accounts.saveAndFlush(account);
        } catch (DataIntegrityViolationException ex) {
            if (isUsernameConflict(ex)) {
                events.record(Event.REGISTER, Outcome.REJECTED, null);
                throw new UsernameUnavailableException();
            }
            throw ex;
        }
        events.record(Event.REGISTER, Outcome.SUCCESS, account.getId());
        return account;
    }

    /** Result of an availability check (contracts/accounts-api.md). */
    public enum Availability {
        AVAILABLE,
        UNAVAILABLE,
        USERNAME_INVALID
    }

    /**
     * Advisory availability check (FR-008): the rename re-checks. The caller's own row is ignored,
     * so their current name in any case is available.
     */
    @Transactional(readOnly = true)
    public Availability checkAvailability(UUID userId, String candidate) {
        if (!usernamePolicy.isValid(candidate)) {
            return Availability.USERNAME_INVALID;
        }
        if (usernamePolicy.isReserved(candidate) || accounts.existsByUsernameIgnoreCaseAndIdNot(candidate, userId)) {
            return Availability.UNAVAILABLE;
        }
        return Availability.AVAILABLE;
    }

    /**
     * Renames the account (FR-008, FR-024); the ID is unchanged. A case-only change of the own name
     * is allowed. The unique index decides a race with another account (SC-006); the version
     * column detects a parallel change of this account (data-model.md UserAccount.version).
     */
    @Transactional
    public UserAccount rename(UUID userId, String newUsername) {
        List<FieldError> errors = usernamePolicy.validate("username", newUsername);
        if (!errors.isEmpty()) {
            events.record(Event.USERNAME_CHANGE, Outcome.REJECTED, userId);
            throw new ValidationFailedException(errors);
        }
        if (usernamePolicy.isReserved(newUsername)
                || accounts.existsByUsernameIgnoreCaseAndIdNot(newUsername, userId)) {
            events.record(Event.USERNAME_CHANGE, Outcome.REJECTED, userId);
            throw new UsernameUnavailableException();
        }

        UserAccount account = accounts.findById(userId).orElseThrow(NotAuthenticatedException::new);
        account.rename(newUsername);
        try {
            accounts.saveAndFlush(account);
        } catch (DataIntegrityViolationException ex) {
            if (isUsernameConflict(ex)) {
                events.record(Event.USERNAME_CHANGE, Outcome.REJECTED, userId);
                throw new UsernameUnavailableException();
            }
            throw ex;
        } catch (ObjectOptimisticLockingFailureException ex) {
            events.record(Event.USERNAME_CHANGE, Outcome.REJECTED, userId);
            throw new AccountChangedConcurrentlyException();
        }
        events.record(Event.USERNAME_CHANGE, Outcome.SUCCESS, userId);
        return account;
    }

    /**
     * Changes the password (FR-013). The row is locked first, which serializes this against a
     * deletion or another change; the current password is verified before any rule runs. Every
     * other session of the account is removed in the same transaction (FR-020, research R3); the
     * caller then gives the current session a new ID. An administrator's change and refused attempts
     * are audited (009 research R14).
     */
    @Transactional
    public void changePassword(
            UUID userId,
            String currentSessionId,
            String currentPassword,
            String newPassword,
            String newPasswordConfirmation) {
        UserAccount account = lockedAccount(userId);
        String storedHash = account.getPasswordHash();
        if (!passwordEncoder.matches(currentPassword, storedHash)) {
            events.record(Event.PASSWORD_CHANGE, Outcome.REJECTED, userId);
            auditRefusedPasswordChange(account, "CURRENT_PASSWORD_INCORRECT");
            throw new CurrentPasswordIncorrectException();
        }

        List<FieldError> errors = new ArrayList<>();
        passwordPolicy
                .validateChange(
                        "newPassword",
                        newPassword,
                        account.getUsername(),
                        candidate -> passwordEncoder.matches(candidate, storedHash))
                .ifPresent(errors::add);
        passwordPolicy
                .confirmation("newPasswordConfirmation", newPassword, newPasswordConfirmation)
                .ifPresent(errors::add);
        if (!errors.isEmpty()) {
            events.record(Event.PASSWORD_CHANGE, Outcome.REJECTED, userId);
            auditRefusedPasswordChange(account, "VALIDATION_FAILED");
            throw new ValidationFailedException(errors);
        }

        account.changePasswordHash(passwordEncoder.encode(newPassword));
        accounts.saveAndFlush(account);
        accountSessions.deleteAllExcept(userId, currentSessionId);
        if (account.isAdmin()) {
            auditLog.record(AuditActorKind.ADMIN, userId, AuditAction.PASSWORD_CHANGED, null, null);
        }
        events.record(Event.PASSWORD_CHANGE, Outcome.SUCCESS, userId);
    }

    /**
     * Deletes the account permanently (FR-016, FR-023). One transaction locks the row, verifies the
     * password, removes every session and then the account, so a failure at any step leaves both in
     * place (SC-009).
     *
     * <p>Later features add tables that reference {@code user_account} with {@code ON DELETE
     * CASCADE} foreign keys; their rows are removed by the same DELETE and therefore join this
     * transaction (ADR-0011).
     */
    @Transactional
    public void delete(UUID userId, String password) {
        UserAccount account = lockedAccount(userId);
        if (!passwordEncoder.matches(password, account.getPasswordHash())) {
            events.record(Event.ACCOUNT_DELETE, Outcome.REJECTED, userId);
            throw new CurrentPasswordIncorrectException();
        }
        accountSessions.deleteAll(userId);
        accounts.delete(account);
        accounts.flush();
        // Listeners remove what lives outside the database (photo files) once this commits (008 R11).
        publisher.publishEvent(new AccountDeleted(userId));
        events.record(Event.ACCOUNT_DELETE, Outcome.SUCCESS, userId);
    }

    private void auditRefusedPasswordChange(UserAccount account, String reason) {
        if (account.isAdmin()) {
            auditLog.recordRefusal(
                    AuditActorKind.ADMIN, account.getId(), AuditAction.PASSWORD_CHANGED, null, null, reason);
        }
    }

    private UserAccount lockedAccount(UUID userId) {
        return accounts.findByIdForUpdate(userId).orElseThrow(NotAuthenticatedException::new);
    }

    /** True when the violation is the case-insensitive username index, i.e. a lost race. */
    static boolean isUsernameConflict(DataIntegrityViolationException ex) {
        for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
            String message = cause.getMessage();
            if (message != null && message.contains(USERNAME_INDEX)) {
                return true;
            }
        }
        return false;
    }
}
