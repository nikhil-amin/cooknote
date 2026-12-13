package com.nikhilamin.cooknote.admin.dto;

/**
 * The dashboard figures (FR-010): accounts with role USER, all saved recipes, submissions waiting
 * or being analysed, and failed submissions.
 */
public record AdminDashboard(long totalUsers, long totalRecipes, long pendingSubmissions, long failedSubmissions) {}
