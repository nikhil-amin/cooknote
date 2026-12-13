package com.nikhilamin.cooknote.admin;

import com.nikhilamin.cooknote.account.AccountPrincipal;
import com.nikhilamin.cooknote.admin.dto.AdminSubmissionDetail;
import com.nikhilamin.cooknote.admin.dto.AdminSubmissionPage;
import com.nikhilamin.cooknote.admin.dto.AdminSubmissionState;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Unfinished AI submissions, for administrators (contracts/admin-api.md). The role is required by
 * the security configuration for everything under {@code /api/v1/admin}.
 */
@RestController
@RequestMapping("/api/v1/admin/submissions")
@Tag(name = "Admin", description = "Administrators only: dashboard and AI analysis management")
public class AdminSubmissionController {

    private final AdminSubmissionService service;

    public AdminSubmissionController(AdminSubmissionService service) {
        this.service = service;
    }

    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            summary = "List submissions in one status",
            description = "PENDING_ANALYSIS, PROCESSING, FAILED or ANALYSIS_READY, newest status change first;"
                    + " pass nextCursor back as cursor. Saved submissions are never listed (FR-011, FR-012).")
    public ResponseEntity<AdminSubmissionPage> list(
            @RequestParam(name = "status", required = false) @Nullable String status,
            @RequestParam(name = "cursor", required = false) @Nullable String cursor,
            @RequestParam(name = "size", required = false) @Nullable Integer size) {
        return noStore(HttpStatus.OK, service.list(status, cursor, size));
    }

    @GetMapping(path = "/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            summary = "View an unfinished submission",
            description = "Original text and every analysis attempt with its failure detail; never a draft or"
                    + " recipe. Saved, unknown and malformed IDs are 404. Audited (FR-012–FR-014).")
    public ResponseEntity<AdminSubmissionDetail> detail(
            @PathVariable("id") String id,
            @Parameter(hidden = true) @AuthenticationPrincipal AccountPrincipal principal) {
        return noStore(HttpStatus.OK, service.detail(principal.id(), parse(id)));
    }

    @GetMapping(path = "/{id}/status", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            summary = "Poll a submission's status",
            description = "Status and last status change only, no content; not audited. The details page polls"
                    + " this and opens the audited details again only when it changes (FR-018). Saved, unknown"
                    + " and malformed IDs are 404.")
    public ResponseEntity<AdminSubmissionState> state(@PathVariable("id") String id) {
        return noStore(HttpStatus.OK, service.state(parse(id)));
    }

    @PostMapping(path = "/{id}/retry", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            summary = "Retry a failed analysis",
            description = "202 when accepted, 200 when already queued or running. The owner's cooldown and"
                    + " retry limit do not apply and are not used up. Rate limited per administrator and audited"
                    + " (FR-015, FR-016).")
    public ResponseEntity<AdminSubmissionDetail> retry(
            @PathVariable("id") String id,
            @Parameter(hidden = true) @AuthenticationPrincipal AccountPrincipal principal) {
        AdminSubmissionService.RetryResult result = service.retry(principal.id(), parse(id));
        return noStore(result.accepted() ? HttpStatus.ACCEPTED : HttpStatus.OK, result.submission());
    }

    /** The ID in the address, or null if it is not one. */
    private static @Nullable UUID parse(String id) {
        try {
            UUID uuid = UUID.fromString(id);
            return uuid.toString().equalsIgnoreCase(id) ? uuid : null;
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static <T> ResponseEntity<T> noStore(HttpStatus status, T body) {
        return ResponseEntity.status(status)
                .cacheControl(CacheControl.noStore())
                .body(body);
    }
}
