package com.nikhilamin.cooknote.account;

import com.nikhilamin.cooknote.account.AccountErrors.AlreadyAuthenticatedException;
import com.nikhilamin.cooknote.account.dto.AccountResponse;
import com.nikhilamin.cooknote.account.dto.RegistrationRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.jspecify.annotations.Nullable;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Accounts", description = "Registration and the signed-in account")
public class RegistrationController {

    private final AccountService accountService;
    private final SessionSignIn sessionSignIn;

    public RegistrationController(AccountService accountService, SessionSignIn sessionSignIn) {
        this.accountService = accountService;
        this.sessionSignIn = sessionSignIn;
    }

    @PostMapping(
            path = "/api/v1/accounts",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            summary = "Register a new account",
            description = "Public. Creates a USER account and signs it in with a new session (FR-001, FR-004).")
    public ResponseEntity<AccountResponse> register(
            @Valid @RequestBody RegistrationRequest body,
            @Parameter(hidden = true) @AuthenticationPrincipal @Nullable AccountPrincipal current,
            HttpServletRequest request,
            HttpServletResponse response) {
        if (current != null) {
            throw new AlreadyAuthenticatedException();
        }
        UserAccount account = accountService.register(body.username(), body.password(), body.passwordConfirmation());
        sessionSignIn.signIn(new AccountPrincipal(account.getId(), account.getRole()), request, response);
        return ResponseEntity.status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(new AccountResponse(account.getUsername(), account.getRole()));
    }
}
