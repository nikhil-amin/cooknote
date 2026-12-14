package com.nikhilamin.cooknote.admin.dto;

/**
 * The dashboard figures (FR-010): accounts with role USER, all saved recipes, submissions waiting
 * or being analysed, and failed submissions.
 */
public record AdminDashboard(
        long totalUsers, long totalRecipes, long pendingSubmissions, long failedSubmissions, Ai ai) {

    /**
     * This UTC month's AI use (012 contracts/admin-api.md). Amounts are US dollars with two
     * decimals; live attempts are those sent to a real model. {@code configured} says whether AI
     * analysis is set up (014 FR-010).
     */
    public record Ai(
            boolean configured,
            String monthSpendUsd,
            String monthBudgetUsd,
            long monthLiveAttempts,
            boolean budgetReached) {}
}
