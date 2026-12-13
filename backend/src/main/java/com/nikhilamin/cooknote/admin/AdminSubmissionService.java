package com.nikhilamin.cooknote.admin;

import com.nikhilamin.cooknote.admin.AdminErrors.AdminRetryThrottledException;
import com.nikhilamin.cooknote.admin.dto.AdminSubmissionDetail;
import com.nikhilamin.cooknote.admin.dto.AdminSubmissionPage;
import com.nikhilamin.cooknote.admin.dto.AdminSubmissionState;
import com.nikhilamin.cooknote.admin.dto.AdminSubmissionSummary;
import com.nikhilamin.cooknote.audit.AuditAction;
import com.nikhilamin.cooknote.audit.AuditActorKind;
import com.nikhilamin.cooknote.audit.AuditLog;
import com.nikhilamin.cooknote.audit.AuditTargetType;
import com.nikhilamin.cooknote.recipe.RecipeContentRules;
import com.nikhilamin.cooknote.shared.web.ApiProblemException;
import com.nikhilamin.cooknote.shared.web.FieldError;
import com.nikhilamin.cooknote.shared.web.KeysetCursor;
import com.nikhilamin.cooknote.shared.web.ValidationFailedException;
import com.nikhilamin.cooknote.submission.SubmissionErrors.SubmissionNotFoundException;
import com.nikhilamin.cooknote.submission.SubmissionEventLog;
import com.nikhilamin.cooknote.submission.SubmissionEventLog.Event;
import com.nikhilamin.cooknote.submission.SubmissionService;
import com.nikhilamin.cooknote.submission.SubmissionStatus;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * An administrator's work on unfinished submissions (FR-011–FR-016). Each action and its audit
 * entry share one transaction, so neither exists without the other (FR-020); a refusal rolls that
 * transaction back and is then recorded on its own.
 */
@Service
public class AdminSubmissionService {

    static final int SIZE_DEFAULT = 20;
    static final int SIZE_MAX = 50;

    private static final String NOT_FOUND = "SUBMISSION_NOT_FOUND";

    private final AdminQueryRepository queries;
    private final SubmissionService submissions;
    private final AdminRetryThrottle throttle;
    private final AuditLog audit;
    private final SubmissionEventLog events;
    private final TransactionTemplate transaction;

    public AdminSubmissionService(
            AdminQueryRepository queries,
            SubmissionService submissions,
            AdminRetryThrottle throttle,
            AuditLog audit,
            SubmissionEventLog events,
            PlatformTransactionManager transactionManager) {
        this.queries = queries;
        this.submissions = submissions;
        this.throttle = throttle;
        this.audit = audit;
        this.events = events;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /**
     * One page of the submissions in one status (FR-011). Absent parameters are {@code null}.
     * Listing changes nothing and is not audited.
     *
     * @throws ValidationFailedException naming every invalid parameter
     */
    public AdminSubmissionPage list(@Nullable String status, @Nullable String cursor, @Nullable Integer size) {
        List<FieldError> errors = new ArrayList<>();
        SubmissionStatus wanted = null;
        if (status == null) {
            errors.add(FieldError.required("status"));
        } else {
            for (SubmissionStatus candidate : SubmissionStatus.values()) {
                // Saved submissions are private to their owner: not a choice (FR-012).
                if (candidate != SubmissionStatus.SAVED && candidate.name().equals(status)) {
                    wanted = candidate;
                }
            }
            if (wanted == null) {
                errors.add(new FieldError("status", FieldError.INVALID, "Choose a status from the list."));
            }
        }
        KeysetCursor after = cursor == null ? null : KeysetCursor.decode(cursor, errors);
        int pageSize = size == null ? SIZE_DEFAULT : size;
        if (pageSize < 1 || pageSize > SIZE_MAX) {
            errors.add(new FieldError(
                    "size", RecipeContentRules.OUT_OF_RANGE, "The page size must be from 1 to " + SIZE_MAX + "."));
        }
        if (!errors.isEmpty() || wanted == null) {
            throw new ValidationFailedException(errors);
        }

        List<AdminSubmissionSummary> rows = queries.page(wanted, after, pageSize);
        if (rows.size() <= pageSize) {
            return new AdminSubmissionPage(rows, null);
        }
        AdminSubmissionSummary last = rows.get(pageSize - 1);
        return new AdminSubmissionPage(
                List.copyOf(rows.subList(0, pageSize)), new KeysetCursor(last.statusChangedAt(), last.id()).encode());
    }

    /**
     * One submission with its history. {@code id} is null when the address holds no ID, which is
     * answered and recorded like an unknown one.
     */
    public AdminSubmissionDetail detail(UUID adminId, @Nullable UUID id) {
        Optional<AdminSubmissionDetail> found = id == null
                ? Optional.empty()
                : Objects.requireNonNull(transaction.execute(status -> {
                    Optional<AdminSubmissionDetail> detail = queries.submissionDetail(id);
                    detail.ifPresent(d -> record(adminId, AuditAction.SUBMISSION_VIEWED, id));
                    return detail;
                }));
        return found.orElseThrow(() -> {
            recordRefusal(adminId, AuditAction.SUBMISSION_VIEWED, id, NOT_FOUND);
            return new SubmissionNotFoundException();
        });
    }

    /**
     * The status of one submission, for polling. It shows no content, so unlike {@link #detail} it
     * is not audited; a missing, saved or malformed ID is 404 as there.
     */
    public AdminSubmissionState state(@Nullable UUID id) {
        return (id == null ? Optional.<AdminSubmissionState>empty() : queries.submissionState(id))
                .orElseThrow(SubmissionNotFoundException::new);
    }

    /** What a retry request did, and the submission as it now is. */
    public record RetryResult(boolean accepted, AdminSubmissionDetail submission) {}

    public RetryResult retry(UUID adminId, @Nullable UUID id) {
        long wait = throttle.tryAcquire(adminId);
        if (wait > 0) {
            throw refused(adminId, id, new AdminRetryThrottledException(wait));
        }
        if (id == null) {
            throw refused(adminId, null, new SubmissionNotFoundException());
        }
        try {
            return Objects.requireNonNull(transaction.execute(status -> {
                boolean accepted = submissions.adminRetry(adminId, id);
                record(adminId, AuditAction.RETRY_REQUESTED, id);
                return new RetryResult(
                        accepted, queries.submissionDetail(id).orElseThrow(SubmissionNotFoundException::new));
            }));
        } catch (ApiProblemException ex) {
            throw refused(adminId, id, ex);
        }
    }

    private ApiProblemException refused(UUID adminId, @Nullable UUID id, ApiProblemException reason) {
        recordRefusal(adminId, AuditAction.RETRY_REQUESTED, id, reason.code());
        if (id != null) {
            events.record(Event.ADMIN_RETRY_REFUSED, id, adminId, null, null);
        }
        return reason;
    }

    private void record(UUID adminId, AuditAction action, UUID id) {
        audit.record(AuditActorKind.ADMIN, adminId, action, AuditTargetType.SUBMISSION, id);
    }

    private void recordRefusal(UUID adminId, AuditAction action, @Nullable UUID id, String reason) {
        audit.recordRefusal(
                AuditActorKind.ADMIN, adminId, action, id == null ? null : AuditTargetType.SUBMISSION, id, reason);
    }
}
