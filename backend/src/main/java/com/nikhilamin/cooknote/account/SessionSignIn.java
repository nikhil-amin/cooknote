package com.nikhilamin.cooknote.account;

import com.nikhilamin.cooknote.shared.security.AbsoluteSessionTimeoutFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Clock;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.stereotype.Component;

/**
 * Signs an account in on the current request, shared by registration and login (research R10):
 * new session ID and CSRF token (FR-018), the security context saved in the session, and the
 * sign-in time recorded for the absolute timeout (research R4).
 */
@Component
public class SessionSignIn {

    /** Session attribute holding the {@link java.time.Instant} of sign-in (data-model.md). */
    public static final String AUTHENTICATED_AT = AbsoluteSessionTimeoutFilter.AUTHENTICATED_AT;

    private final SessionAuthenticationStrategy sessionAuthenticationStrategy;
    private final SecurityContextRepository securityContextRepository;
    private final Clock clock;
    private final SecurityContextHolderStrategy contextHolder = SecurityContextHolder.getContextHolderStrategy();

    public SessionSignIn(
            SessionAuthenticationStrategy sessionAuthenticationStrategy,
            SecurityContextRepository securityContextRepository,
            Clock clock) {
        this.sessionAuthenticationStrategy = sessionAuthenticationStrategy;
        this.securityContextRepository = securityContextRepository;
        this.clock = clock;
    }

    public void signIn(AccountPrincipal principal, HttpServletRequest request, HttpServletResponse response) {
        Authentication authentication =
                UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities());
        sessionAuthenticationStrategy.onAuthentication(authentication, request, response);

        SecurityContext context = contextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        contextHolder.setContext(context);
        securityContextRepository.saveContext(context, request, response);

        request.getSession().setAttribute(AUTHENTICATED_AT, clock.instant());
        issueCsrfToken(request);
    }

    /**
     * Gives the current session a new ID and a new CSRF token, keeping the sign-in time (used after a
     * password change, research R3).
     */
    public void renew(HttpServletRequest request, HttpServletResponse response) {
        Authentication authentication = contextHolder.getContext().getAuthentication();
        sessionAuthenticationStrategy.onAuthentication(authentication, request, response);
        issueCsrfToken(request);
    }

    /** The new CSRF token is deferred; reading it writes the XSRF-TOKEN cookie on this response. */
    static void issueCsrfToken(HttpServletRequest request) {
        if (request.getAttribute(CsrfToken.class.getName()) instanceof CsrfToken token) {
            token.getToken();
        }
    }
}
