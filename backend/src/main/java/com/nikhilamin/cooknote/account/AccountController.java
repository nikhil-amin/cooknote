package com.nikhilamin.cooknote.account;

import com.nikhilamin.cooknote.account.AccountErrors.NotAuthenticatedException;
import com.nikhilamin.cooknote.account.dto.AccountDeletionRequest;
import com.nikhilamin.cooknote.account.dto.AccountResponse;
import com.nikhilamin.cooknote.account.dto.PasswordChangeRequest;
import com.nikhilamin.cooknote.account.dto.UsernameAvailabilityResponse;
import com.nikhilamin.cooknote.account.dto.UsernameChangeRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The signed-in account. Every endpoint acts on the caller's own account only (FR-025). */
@RestController
@RequestMapping("/api/v1/account")
@Tag(name = "Accounts", description = "Registration and the signed-in account")
public class AccountController {

    private final AccountService accountService;
    private final SessionSignIn sessionSignIn;
    private final SecurityContextLogoutHandler logoutHandler = new SecurityContextLogoutHandler();

    public AccountController(AccountService accountService, SessionSignIn sessionSignIn) {
        this.accountService = accountService;
        this.sessionSignIn = sessionSignIn;
    }

    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "The signed-in account")
    public ResponseEntity<AccountResponse> current(
            @Parameter(hidden = true) @AuthenticationPrincipal AccountPrincipal principal) {
        String username = accountService.currentUsername(principal.id()).orElseThrow(NotAuthenticatedException::new);
        return noStore(new AccountResponse(username));
    }

    @GetMapping(path = "/username-availability", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            summary = "Check whether a username is available",
            description = "Advisory only; the change re-checks. The caller's own name is available (FR-008).")
    public ResponseEntity<UsernameAvailabilityResponse> usernameAvailability(
            @RequestParam("username") String candidate,
            @Parameter(hidden = true) @AuthenticationPrincipal AccountPrincipal principal) {
        return noStore(UsernameAvailabilityResponse.of(
                candidate, accountService.checkAvailability(principal.id(), candidate)));
    }

    @PutMapping(
            path = "/username",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            summary = "Change the username",
            description = "The account ID and the session stay the same (FR-008, FR-024).")
    public ResponseEntity<AccountResponse> changeUsername(
            @Valid @RequestBody UsernameChangeRequest body,
            @Parameter(hidden = true) @AuthenticationPrincipal AccountPrincipal principal) {
        UserAccount account = accountService.rename(principal.id(), body.username());
        return noStore(new AccountResponse(account.getUsername()));
    }

    @PutMapping(path = "/password", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            summary = "Change the password",
            description = "Ends every other session; this session gets a new ID and CSRF token (FR-013, FR-020).")
    public ResponseEntity<Void> changePassword(
            @Valid @RequestBody PasswordChangeRequest body,
            @Parameter(hidden = true) @AuthenticationPrincipal AccountPrincipal principal,
            HttpServletRequest request,
            HttpServletResponse response) {
        accountService.changePassword(
                principal.id(),
                request.getSession().getId(),
                body.currentPassword(),
                body.newPassword(),
                body.newPasswordConfirmation());
        // After the commit: the sign-in time is kept, so the absolute timeout is unchanged.
        sessionSignIn.renew(request, response);
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    @PostMapping(path = "/deletion", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            summary = "Delete the account permanently",
            description = "Removes the account and all its sessions in one transaction; the session cookie is"
                    + " cleared (FR-016, FR-023).")
    public ResponseEntity<Void> delete(
            @Valid @RequestBody AccountDeletionRequest body,
            @Parameter(hidden = true) @AuthenticationPrincipal AccountPrincipal principal,
            HttpServletRequest request,
            HttpServletResponse response) {
        accountService.delete(principal.id(), body.password());
        // After the commit: invalidating the session makes Spring Session expire the cookie.
        logoutHandler.logout(
                request, response, SecurityContextHolder.getContext().getAuthentication());
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    static <T> ResponseEntity<T> noStore(T body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }
}
