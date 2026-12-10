package com.nikhilamin.cooknote.account.dto;

import jakarta.validation.constraints.NotBlank;

/** Body of POST /api/v1/session. */
public record LoginRequest(
        @NotBlank String username, @NotBlank String password) {

    /** Masks both fields: a typed username of a failed login must never be logged (FR-027). */
    @Override
    public String toString() {
        return "LoginRequest[username=***, password=***]";
    }
}
