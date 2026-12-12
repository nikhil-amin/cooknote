package com.nikhilamin.cooknote.profile.dto;

/** What a profile says about its user, and nothing more (contracts/profiles-api.md). */
public record ProfileSummary(String username, long publishedRecipeCount) {}
