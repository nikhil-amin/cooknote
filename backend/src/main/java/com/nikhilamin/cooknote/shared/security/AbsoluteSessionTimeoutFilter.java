package com.nikhilamin.cooknote.shared.security;

import com.nikhilamin.cooknote.account.AccountPrincipal;
import com.nikhilamin.cooknote.account.SecurityEventLog;
import com.nikhilamin.cooknote.account.SecurityEventLog.Event;
import com.nikhilamin.cooknote.account.SecurityEventLog.Outcome;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Ends a session once the absolute timeout has passed since sign-in, however active it is (FR-019,
 * research R4). Runs inside the security filter chain before authorization, so the request then
 * continues as anonymous and a protected endpoint answers 401.
 */
public class AbsoluteSessionTimeoutFilter extends OncePerRequestFilter {

    /** Session attribute holding the {@link Instant} of sign-in (data-model.md). */
    public static final String AUTHENTICATED_AT = "cooknote.authenticatedAt";

    private final Clock clock;
    private final SessionProperties properties;
    private final SecurityEventLog events;
    private final SecurityContextHolderStrategy contextHolder = SecurityContextHolder.getContextHolderStrategy();

    public AbsoluteSessionTimeoutFilter(Clock clock, SessionProperties properties, SecurityEventLog events) {
        this.clock = clock;
        this.properties = properties;
        this.events = events;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        HttpSession session = request.getSession(false);
        if (session != null
                && session.getAttribute(AUTHENTICATED_AT) instanceof Instant authenticatedAt
                && !clock.instant().isBefore(authenticatedAt.plus(properties.absoluteTimeout()))) {
            UUID userId = currentUserId();
            session.invalidate();
            contextHolder.clearContext();
            events.record(Event.SESSION_ABSOLUTE_TIMEOUT, Outcome.EXPIRED, userId);
        }
        chain.doFilter(request, response);
    }

    private UUID currentUserId() {
        Authentication authentication = contextHolder.getContext().getAuthentication();
        return authentication != null && authentication.getPrincipal() instanceof AccountPrincipal principal
                ? principal.id()
                : null;
    }
}
