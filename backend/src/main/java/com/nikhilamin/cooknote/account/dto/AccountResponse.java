package com.nikhilamin.cooknote.account.dto;

/** The signed-in account as the API shows it. The internal ID, role and hash are never returned. */
public record AccountResponse(String username) {}
