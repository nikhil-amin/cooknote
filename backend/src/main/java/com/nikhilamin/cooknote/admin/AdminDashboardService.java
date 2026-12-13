package com.nikhilamin.cooknote.admin;

import com.nikhilamin.cooknote.admin.dto.AdminDashboard;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The dashboard figures (FR-010). Reading them is not audited. */
@Service
public class AdminDashboardService {

    private final AdminQueryRepository queries;

    public AdminDashboardService(AdminQueryRepository queries) {
        this.queries = queries;
    }

    @Transactional(readOnly = true)
    public AdminDashboard dashboard() {
        return queries.dashboard();
    }
}
