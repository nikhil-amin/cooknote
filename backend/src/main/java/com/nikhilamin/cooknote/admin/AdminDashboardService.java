package com.nikhilamin.cooknote.admin;

import com.nikhilamin.cooknote.admin.dto.AdminDashboard;
import com.nikhilamin.cooknote.submission.analysis.AiProperties;
import com.nikhilamin.cooknote.submission.usage.AiLimits;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The dashboard figures (FR-010). Reading them is not audited. */
@Service
public class AdminDashboardService {

    private final AdminQueryRepository queries;

    private final AiLimits limits;
    private final AiProperties ai;

    public AdminDashboardService(AdminQueryRepository queries, AiLimits limits, AiProperties ai) {
        this.queries = queries;
        this.limits = limits;
        this.ai = ai;
    }

    @Transactional(readOnly = true)
    public AdminDashboard dashboard() {
        return queries.dashboard(limits.monthStart(), ai.monthlyBudgetUsd(), ai.configured());
    }
}
