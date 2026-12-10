package com.nikhilamin.cooknote.account.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.nikhilamin.cooknote.account.AccountService.Availability;
import org.jspecify.annotations.Nullable;

/**
 * Body of GET /api/v1/account/username-availability. {@code reason} is {@code UNAVAILABLE} (taken
 * or reserved, not told apart) or {@code USERNAME_INVALID}, and absent when available.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record UsernameAvailabilityResponse(
        String username, boolean available, @Nullable String reason) {

    public static UsernameAvailabilityResponse of(String username, Availability availability) {
        return availability == Availability.AVAILABLE
                ? new UsernameAvailabilityResponse(username, true, null)
                : new UsernameAvailabilityResponse(username, false, availability.name());
    }
}
