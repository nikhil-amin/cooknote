package com.nikhilamin.cooknote.account;

import java.util.UUID;

/**
 * Published inside the account deletion transaction, after the account row is gone (008 research
 * R11, ADR-0011). Rows that reference the account are already removed by cascade; listeners that
 * must remove something outside the database do so after commit.
 */
public record AccountDeleted(UUID userId) {}
