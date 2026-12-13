package com.nikhilamin.cooknote.account.dto;

/**
 * The signed-in account as the API shows it to that account: its username and its role,
 * {@code USER} or {@code ADMIN}, so the client can send it to the right place (009 research R3).
 * The internal ID and the hash are never returned.
 */
public record AccountResponse(String username, String role) {}
