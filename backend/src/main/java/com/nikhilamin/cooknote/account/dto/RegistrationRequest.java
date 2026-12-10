package com.nikhilamin.cooknote.account.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * Body of POST /api/v1/accounts. Bean Validation checks presence only; the rules live in the
 * account policies (research R14). There is no role field: the role is always USER (FR-003).
 */
public record RegistrationRequest(
        @NotBlank String username,
        @NotBlank String password,
        @NotBlank String passwordConfirmation) {

    @Override
    public String toString() {
        return "RegistrationRequest[username=" + username + ", password=***, passwordConfirmation=***]";
    }
}
