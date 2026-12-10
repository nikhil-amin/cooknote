package com.nikhilamin.cooknote.account.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

/** Body of GET /api/v1/session. {@code account} is present only when signed in. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record SessionResponse(
        boolean authenticated, @Nullable AccountResponse account) {

    public static SessionResponse signedIn(String username) {
        return new SessionResponse(true, new AccountResponse(username));
    }

    public static SessionResponse signedOut() {
        return new SessionResponse(false, null);
    }
}
