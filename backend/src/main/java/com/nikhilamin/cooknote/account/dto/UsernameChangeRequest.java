package com.nikhilamin.cooknote.account.dto;

import jakarta.validation.constraints.NotBlank;

/** Body of PUT /api/v1/account/username. The rules live in UsernamePolicy (research R14). */
public record UsernameChangeRequest(@NotBlank String username) {}
