package com.nikhilamin.cooknote.shared.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.nikhilamin.cooknote.account.AccountPrincipal;
import com.nikhilamin.cooknote.account.SecurityEventLog;
import com.nikhilamin.cooknote.account.SecurityEventLog.Event;
import com.nikhilamin.cooknote.account.SecurityEventLog.Outcome;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

/** FR-019, research R4. */
class AbsoluteSessionTimeoutFilterTest {

    private static final Instant NOW = Instant.parse("2026-12-24T12:00:00Z");
    private static final SessionProperties PROPERTIES =
            new SessionProperties(Duration.ofHours(24), Duration.ofDays(14));

    private final UUID userId = UUID.randomUUID();
    private SecurityEventLog events;
    private AbsoluteSessionTimeoutFilter filter;
    private MockHttpSession session;
    private MockHttpServletRequest request;
    private MockFilterChain chain;

    @BeforeEach
    void setUp() {
        events = mock(SecurityEventLog.class);
        filter = new AbsoluteSessionTimeoutFilter(Clock.fixed(NOW, ZoneOffset.UTC), PROPERTIES, events);
        session = new MockHttpSession();
        request = new MockHttpServletRequest("GET", "/api/v1/account");
        request.setSession(session);
        chain = new MockFilterChain();

        AccountPrincipal principal = new AccountPrincipal(userId, "USER");
        SecurityContextHolder.getContext()
                .setAuthentication(
                        UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities()));
    }

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void sessionOlderThanTheAbsoluteTimeoutIsInvalidated() throws Exception {
        session.setAttribute(AbsoluteSessionTimeoutFilter.AUTHENTICATED_AT, NOW.minus(Duration.ofDays(14)));

        filter.doFilter(request, new MockHttpServletResponse(), chain);

        assertThat(session.isInvalid()).isTrue();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        verify(events).record(Event.SESSION_ABSOLUTE_TIMEOUT, Outcome.EXPIRED, userId);
        assertThat(chain.getRequest()).as("request continues, now anonymous").isNotNull();
    }

    @Test
    void youngerSessionIsUntouched() throws Exception {
        session.setAttribute(
                AbsoluteSessionTimeoutFilter.AUTHENTICATED_AT,
                NOW.minus(Duration.ofDays(14)).plusSeconds(1));

        filter.doFilter(request, new MockHttpServletResponse(), chain);

        assertThat(session.isInvalid()).isFalse();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
        verify(events, never()).record(any(), any(), any());
    }

    @Test
    void sessionWithoutTheAttributeIsUntouched() throws Exception {
        filter.doFilter(request, new MockHttpServletResponse(), chain);

        assertThat(session.isInvalid()).isFalse();
        verify(events, never()).record(any(), any(), any());
    }

    @Test
    void requestWithoutSessionPassesThrough() throws Exception {
        MockHttpServletRequest anonymous = new MockHttpServletRequest("GET", "/api/v1/status");

        filter.doFilter(anonymous, new MockHttpServletResponse(), chain);

        assertThat(anonymous.getSession(false)).isNull();
        assertThat(chain.getRequest()).isSameAs(anonymous);
    }
}
