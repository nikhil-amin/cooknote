package com.nikhilamin.cooknote.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.nikhilamin.cooknote.account.AccountErrors.CurrentPasswordIncorrectException;
import com.nikhilamin.cooknote.account.AccountErrors.ValidationFailedException;
import com.nikhilamin.cooknote.account.SecurityEventLog.Event;
import com.nikhilamin.cooknote.account.SecurityEventLog.Outcome;
import com.nikhilamin.cooknote.audit.AuditLog;
import com.nikhilamin.cooknote.shared.web.FieldError;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Spec US3, FR-013, FR-020, data-model.md Concurrency. */
class AccountServicePasswordTest {

    private static final String SESSION_ID = "current-session";
    private static final String CURRENT = "simmering-tomatoes-42";
    private static final String NEW = "roasted-peppers-and-garlic";

    private UserAccountRepository accounts;
    private PasswordPolicy passwordPolicy;
    private PasswordEncoder passwordEncoder;
    private AccountSessions accountSessions;
    private SecurityEventLog events;
    private AccountService service;
    private UserAccount account;

    @BeforeEach
    void setUp() {
        accounts = mock(UserAccountRepository.class);
        passwordPolicy = mock(PasswordPolicy.class);
        passwordEncoder = mock(PasswordEncoder.class);
        accountSessions = mock(AccountSessions.class);
        events = mock(SecurityEventLog.class);
        service = new AccountService(
                accounts,
                new UsernamePolicy(),
                passwordPolicy,
                passwordEncoder,
                accountSessions,
                events,
                mock(ApplicationEventPublisher.class),
                mock(AuditLog.class),
                Clock.systemUTC());

        account = UserAccount.newUser("Cook_Book", "{argon2}old", Instant.parse("2026-12-01T00:00:00Z"));
        when(accounts.findByIdForUpdate(account.getId())).thenReturn(Optional.of(account));
        when(passwordEncoder.matches(CURRENT, "{argon2}old")).thenReturn(true);
        when(passwordEncoder.encode(NEW)).thenReturn("{argon2}new");
        when(passwordPolicy.validateChange(eq("newPassword"), eq(NEW), eq("Cook_Book"), any()))
                .thenReturn(Optional.empty());
        when(passwordPolicy.confirmation("newPasswordConfirmation", NEW, NEW)).thenReturn(Optional.empty());
    }

    @Test
    void locksVerifiesThenUpdatesAndRemovesOtherSessions() {
        service.changePassword(account.getId(), SESSION_ID, CURRENT, NEW, NEW);

        InOrder order = inOrder(accounts, passwordEncoder, passwordPolicy, accountSessions);
        order.verify(accounts).findByIdForUpdate(account.getId());
        order.verify(passwordEncoder).matches(CURRENT, "{argon2}old");
        order.verify(passwordPolicy).validateChange(eq("newPassword"), eq(NEW), eq("Cook_Book"), any());
        order.verify(accountSessions).deleteAllExcept(account.getId(), SESSION_ID);

        assertThat(account.getPasswordHash()).isEqualTo("{argon2}new");
        verify(events).record(Event.PASSWORD_CHANGE, Outcome.SUCCESS, account.getId());
    }

    @Test
    void unchangedCheckComparesWithTheStoredHash() {
        service.changePassword(account.getId(), SESSION_ID, CURRENT, NEW, NEW);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Predicate<String>> matchesCurrent = ArgumentCaptor.forClass(Predicate.class);
        verify(passwordPolicy).validateChange(eq("newPassword"), eq(NEW), eq("Cook_Book"), matchesCurrent.capture());
        assertThat(matchesCurrent.getValue().test(CURRENT)).isTrue();
    }

    @Test
    void wrongCurrentPasswordStopsBeforeThePolicyAndChangesNothing() {
        assertThatThrownBy(() -> service.changePassword(account.getId(), SESSION_ID, "wrong", NEW, NEW))
                .isInstanceOf(CurrentPasswordIncorrectException.class);

        verifyNoInteractions(passwordPolicy, accountSessions);
        verify(passwordEncoder, never()).encode(anyString());
        assertThat(account.getPasswordHash()).isEqualTo("{argon2}old");
        verify(events).record(Event.PASSWORD_CHANGE, Outcome.REJECTED, account.getId());
    }

    @Test
    void policyViolationChangesNothing() {
        FieldError tooCommon = new FieldError("newPassword", "PASSWORD_TOO_COMMON", "x");
        when(passwordPolicy.validateChange(eq("newPassword"), eq("password1"), eq("Cook_Book"), any()))
                .thenReturn(Optional.of(tooCommon));
        when(passwordPolicy.confirmation("newPasswordConfirmation", "password1", "password1"))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.changePassword(account.getId(), SESSION_ID, CURRENT, "password1", "password1"))
                .isInstanceOfSatisfying(
                        ValidationFailedException.class,
                        ex -> assertThat(ex.errors()).containsExactly(tooCommon));

        verifyNoInteractions(accountSessions);
        assertThat(account.getPasswordHash()).isEqualTo("{argon2}old");
        verify(events).record(Event.PASSWORD_CHANGE, Outcome.REJECTED, account.getId());
    }

    @Test
    void unknownAccountIsNotAuthenticated() {
        UUID missing = UUID.randomUUID();
        when(accounts.findByIdForUpdate(missing)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.changePassword(missing, SESSION_ID, CURRENT, NEW, NEW))
                .isInstanceOf(AccountErrors.NotAuthenticatedException.class);
    }
}
