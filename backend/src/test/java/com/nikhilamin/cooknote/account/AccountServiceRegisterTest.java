package com.nikhilamin.cooknote.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nikhilamin.cooknote.account.AccountErrors.UsernameUnavailableException;
import com.nikhilamin.cooknote.account.AccountErrors.ValidationFailedException;
import com.nikhilamin.cooknote.account.SecurityEventLog.Event;
import com.nikhilamin.cooknote.account.SecurityEventLog.Outcome;
import com.nikhilamin.cooknote.audit.AuditLog;
import com.nikhilamin.cooknote.shared.web.FieldError;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Spec US1, FR-003, SC-006: registration rules, race translation and events. */
class AccountServiceRegisterTest {

    private static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");
    private static final String PASSWORD = "simmering-tomatoes-42";

    private UserAccountRepository accounts;
    private UsernamePolicy usernamePolicy;
    private PasswordPolicy passwordPolicy;
    private PasswordEncoder passwordEncoder;
    private SecurityEventLog events;
    private AccountService service;

    @BeforeEach
    void setUp() {
        accounts = mock(UserAccountRepository.class);
        usernamePolicy = mock(UsernamePolicy.class);
        passwordPolicy = mock(PasswordPolicy.class);
        passwordEncoder = mock(PasswordEncoder.class);
        events = mock(SecurityEventLog.class);
        service = new AccountService(
                accounts,
                usernamePolicy,
                passwordPolicy,
                passwordEncoder,
                mock(AccountSessions.class),
                events,
                mock(ApplicationEventPublisher.class),
                mock(AuditLog.class),
                Clock.fixed(NOW, ZoneOffset.UTC));

        when(usernamePolicy.validate("username", "Cook_Book")).thenReturn(List.of());
        when(passwordPolicy.validate("password", PASSWORD, "Cook_Book")).thenReturn(Optional.empty());
        when(passwordPolicy.confirmation("passwordConfirmation", PASSWORD, PASSWORD))
                .thenReturn(Optional.empty());
        when(passwordEncoder.encode(PASSWORD)).thenReturn("{argon2}hash");
        when(accounts.saveAndFlush(any(UserAccount.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void savesAUserAccountWithTheHashAndRecordsSuccess() {
        UserAccount account = service.register("Cook_Book", PASSWORD, PASSWORD);

        verify(usernamePolicy).validate("username", "Cook_Book");
        verify(passwordPolicy).validate("password", PASSWORD, "Cook_Book");
        verify(passwordPolicy).confirmation("passwordConfirmation", PASSWORD, PASSWORD);

        ArgumentCaptor<UserAccount> saved = ArgumentCaptor.forClass(UserAccount.class);
        verify(accounts).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getUsername()).isEqualTo("Cook_Book");
        assertThat(saved.getValue().getPasswordHash()).isEqualTo("{argon2}hash");
        assertThat(saved.getValue().getRole()).isEqualTo("USER");
        assertThat(saved.getValue().getCreatedAt()).isEqualTo(NOW);
        assertThat(saved.getValue().getId()).isNotNull();

        assertThat(account).isSameAs(saved.getValue());
        verify(events).record(Event.REGISTER, Outcome.SUCCESS, account.getId());
    }

    @Test
    void collectsEveryFieldErrorAndRecordsRejectionWithoutUserId() {
        FieldError usernameError = new FieldError("username", "USERNAME_INVALID", "x");
        FieldError passwordError = new FieldError("password", "PASSWORD_TOO_SHORT", "x");
        FieldError mismatch = new FieldError("passwordConfirmation", "PASSWORD_CONFIRMATION_MISMATCH", "x");
        when(usernamePolicy.validate("username", "a b")).thenReturn(List.of(usernameError));
        when(passwordPolicy.validate("password", "short", "a b")).thenReturn(Optional.of(passwordError));
        when(passwordPolicy.confirmation("passwordConfirmation", "short", "other"))
                .thenReturn(Optional.of(mismatch));

        assertThatThrownBy(() -> service.register("a b", "short", "other"))
                .isInstanceOfSatisfying(
                        ValidationFailedException.class,
                        ex -> assertThat(ex.errors()).containsExactly(usernameError, passwordError, mismatch));

        verify(accounts, never()).saveAndFlush(any());
        verify(events).record(Event.REGISTER, Outcome.REJECTED, null);
    }

    @Test
    void reservedNameIsUnavailable() {
        when(usernamePolicy.validate("username", "Admin")).thenReturn(List.of());
        when(passwordPolicy.validate("password", PASSWORD, "Admin")).thenReturn(Optional.empty());
        when(usernamePolicy.isReserved("Admin")).thenReturn(true);

        assertThatThrownBy(() -> service.register("Admin", PASSWORD, PASSWORD))
                .isInstanceOf(UsernameUnavailableException.class);

        verify(accounts, never()).saveAndFlush(any());
        verify(events).record(Event.REGISTER, Outcome.REJECTED, null);
    }

    @Test
    void existingNameIsUnavailable() {
        when(accounts.existsByUsernameIgnoreCase("Cook_Book")).thenReturn(true);

        assertThatThrownBy(() -> service.register("Cook_Book", PASSWORD, PASSWORD))
                .isInstanceOf(UsernameUnavailableException.class);

        verify(accounts, never()).saveAndFlush(any());
    }

    @Test
    void uniqueIndexViolationIsTranslatedToUsernameUnavailable() {
        when(accounts.saveAndFlush(any(UserAccount.class)))
                .thenThrow(
                        new DataIntegrityViolationException(
                                "could not execute statement",
                                new SQLException(
                                        "ERROR: duplicate key value violates unique constraint \"user_account_username_lower_uq\"")));

        assertThatThrownBy(() -> service.register("Cook_Book", PASSWORD, PASSWORD))
                .isInstanceOf(UsernameUnavailableException.class);

        verify(events).record(Event.REGISTER, Outcome.REJECTED, null);
    }

    @Test
    void otherIntegrityViolationsAreNotHidden() {
        when(accounts.saveAndFlush(any(UserAccount.class)))
                .thenThrow(new DataIntegrityViolationException("other", new SQLException("other constraint")));

        assertThatThrownBy(() -> service.register("Cook_Book", PASSWORD, PASSWORD))
                .isInstanceOf(DataIntegrityViolationException.class);

        verify(events, never()).record(any(), any(), isNull());
    }
}
