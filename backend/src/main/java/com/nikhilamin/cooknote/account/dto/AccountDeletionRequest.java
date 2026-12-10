package com.nikhilamin.cooknote.account.dto;

import jakarta.validation.constraints.NotBlank;

/** Body of POST /api/v1/account/deletion: the password is re-entered to confirm (FR-016). */
public record AccountDeletionRequest(@NotBlank String password) {

    @Override
    public String toString() {
        return "AccountDeletionRequest[password=***]";
    }
}
