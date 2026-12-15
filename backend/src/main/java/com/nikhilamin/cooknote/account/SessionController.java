package com.nikhilamin.cooknote.account;

import com.nikhilamin.cooknote.account.AccountErrors.InvalidCredentialsException;
import com.nikhilamin.cooknote.account.AccountErrors.LoginThrottledException;
import com.nikhilamin.cooknote.account.AccountUserDetailsService.VerifiableAccount;
import com.nikhilamin.cooknote.account.SecurityEventLog.Event;
import com.nikhilamin.cooknote.account.SecurityEventLog.Outcome;
import com.nikhilamin.cooknote.account.dto.AccountResponse;
import com.nikhilamin.cooknote.account.dto.LoginRequest;
import com.nikhilamin.cooknote.account.dto.SessionResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.jspecify.annotations.Nullable;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/session")
@Tag(name = "Session", description = "Sign-in state, login and logout")
public class SessionController {

    private final AccountService accountService;
    private final AuthenticationManager authenticationManager;
    private final LoginThrottle loginThrottle;
    private final SessionSignIn sessionSignIn;
    private final SecurityEventLog events;
    private final SecurityContextLogoutHandler logoutHandler = new SecurityContextLogoutHandler();

    public SessionController(
            AccountService accountService,
            AuthenticationManager authenticationManager,
            LoginThrottle loginThrottle,
            SessionSignIn sessionSignIn,
            SecurityEventLog events) {
        this.accountService = accountService;
        this.authenticationManager = authenticationManager;
        this.loginThrottle = loginThrottle;
        this.sessionSignIn = sessionSignIn;
        this.events = events;
    }

    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            summary = "Current sign-in state",
            description = "Public. Always issues the XSRF-TOKEN cookie needed for state-changing requests.")
    public ResponseEntity<SessionResponse> current(
            @Parameter(hidden = true) @AuthenticationPrincipal @Nullable AccountPrincipal principal,
            @Parameter(hidden = true) CsrfToken csrfToken) {
        // Reading the deferred token writes the cookie, so the SPA has one before its first POST.
        csrfToken.getToken();

        SessionResponse body = principal == null
                ? SessionResponse.signedOut()
                : accountService
                        .currentAccount(principal.id())
                        .map(SessionResponse::signedIn)
                        .orElseGet(SessionResponse::signedOut);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            summary = "Log in",
            description = "Public. The username is matched ignoring case. Throttled after repeated failures.")
    public ResponseEntity<AccountResponse> login(
            @Valid @RequestBody LoginRequest body, HttpServletRequest request, HttpServletResponse response) {
        // getRemoteAddr only. In production Tomcat has already replaced it with the client address
        // from X-Forwarded-For, but only when the request came through a trusted (private-address)
        // proxy; a header sent by anyone else is ignored. See server.forward-headers-strategy.
        String client = request.getRemoteAddr();
        long wait = loginThrottle.secondsUntilAllowed(body.username(), client);
        if (wait > 0) {
            events.record(Event.LOGIN, Outcome.THROTTLED, null);
            throw new LoginThrottledException(wait);
        }

        Authentication authenticated;
        try {
            authenticated = authenticationManager.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated(body.username(), body.password()));
        } catch (BadCredentialsException ex) {
            // Same answer for a wrong password and an unknown username.
            loginThrottle.recordFailure(body.username(), client);
            events.record(Event.LOGIN, Outcome.FAILURE, null);
            throw new InvalidCredentialsException();
        }

        loginThrottle.recordSuccess(body.username(), client);
        VerifiableAccount account = (VerifiableAccount) authenticated.getPrincipal();
        // Before the session exists: an administrator whose sign-in cannot be recorded is not signed in.
        if (account.principal().isAdmin()) {
            accountService.recordAdminSignIn(account.principal().id());
        }
        sessionSignIn.signIn(account.principal(), request, response);
        events.record(Event.LOGIN, Outcome.SUCCESS, account.principal().id());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new AccountResponse(
                        account.storedUsername(), account.principal().role()));
    }

    @DeleteMapping
    @Operation(
            summary = "Log out",
            description = "Ends the current session only. Idempotent: answers 204 without a session too.")
    public ResponseEntity<Void> logout(
            @Parameter(hidden = true) @AuthenticationPrincipal @Nullable AccountPrincipal principal,
            HttpServletRequest request,
            HttpServletResponse response) {
        if (principal != null && principal.isAdmin()) {
            accountService.recordAdminSignOut(principal.id());
        }
        logoutHandler.logout(
                request, response, SecurityContextHolder.getContext().getAuthentication());
        if (principal != null) {
            events.record(Event.LOGOUT, Outcome.SUCCESS, principal.id());
        }
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }
}
