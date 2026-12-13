package com.nikhilamin.cooknote.admin;

import com.nikhilamin.cooknote.admin.dto.AdminDashboard;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The administrator's entry point (contracts/admin-api.md). */
@RestController
@RequestMapping("/api/v1/admin/dashboard")
@Tag(name = "Admin", description = "Administrators only: dashboard and AI analysis management")
public class AdminDashboardController {

    private final AdminDashboardService service;

    public AdminDashboardController(AdminDashboardService service) {
        this.service = service;
    }

    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            summary = "Dashboard figures",
            description = "Users (role USER), saved recipes, submissions waiting or in progress, and failed"
                    + " submissions (FR-010).")
    public ResponseEntity<AdminDashboard> dashboard() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.dashboard());
    }
}
