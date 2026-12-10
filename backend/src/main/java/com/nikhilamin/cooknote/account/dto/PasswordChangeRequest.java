package com.nikhilamin.cooknote.account.dto;

import jakarta.validation.constraints.NotBlank;

/** Body of PUT /api/v1/account/password. */
public record PasswordChangeRequest(
        @NotBlank String currentPassword,
        @NotBlank String newPassword,
        @NotBlank String newPasswordConfirmation) {

    @Override
    public String toString() {
        return "PasswordChangeRequest[currentPassword=***, newPassword=***, newPasswordConfirmation=***]";
    }
}
