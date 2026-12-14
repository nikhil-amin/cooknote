package com.nikhilamin.cooknote.submission;

import com.nikhilamin.cooknote.photo.PhotoService;
import com.nikhilamin.cooknote.photo.ProcessedPhoto;
import com.nikhilamin.cooknote.recipe.RecipeContentRules;
import com.nikhilamin.cooknote.recipe.dto.RecipePhoto;
import com.nikhilamin.cooknote.shared.web.FieldError;
import com.nikhilamin.cooknote.shared.web.ValidationFailedException;
import com.nikhilamin.cooknote.submission.SubmissionErrors.AnalysisNotConfiguredException;
import com.nikhilamin.cooknote.submission.SubmissionErrors.AnalysisPausedException;
import com.nikhilamin.cooknote.submission.SubmissionErrors.DailyAnalysisLimitReachedException;
import com.nikhilamin.cooknote.submission.SubmissionErrors.RetryLimitReachedException;
import com.nikhilamin.cooknote.submission.SubmissionErrors.RetryNotYetAvailableException;
import com.nikhilamin.cooknote.submission.SubmissionErrors.SubmissionAlreadySavedException;
import com.nikhilamin.cooknote.submission.SubmissionErrors.SubmissionLockedException;
import com.nikhilamin.cooknote.submission.SubmissionErrors.SubmissionNotFoundException;
import com.nikhilamin.cooknote.submission.SubmissionErrors.SubmissionStatusConflictException;
import com.nikhilamin.cooknote.submission.SubmissionErrors.SubmissionVersionConflictException;
import com.nikhilamin.cooknote.submission.SubmissionEventLog.Event;
import com.nikhilamin.cooknote.submission.analysis.AiProperties;
import com.nikhilamin.cooknote.submission.dto.SubmissionPage;
import com.nikhilamin.cooknote.submission.dto.SubmissionResponse;
import com.nikhilamin.cooknote.submission.usage.AiLimits;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Entry use cases for the owner: add, read, list, edit, delete and retry (010 FR-001–FR-024). Every
 * operation is scoped to the signed-in owner; another user's entry is answered exactly like an
 * unknown one. An entry becomes a recipe only through {@link AnalysisWorker}.
 */
@Service
public class SubmissionService {

    public static final int PAGE_SIZE_MAX = 50;

    private final SubmissionRepository submissions;
    private final PhotoService photoService;
    private final SubmissionProperties properties;
    private final EntryProperties entry;
    private final AiLimits limits;
    private final AiProperties ai;
    private final SubmissionEventLog events;
    private final Clock clock;

    public SubmissionService(
            SubmissionRepository submissions,
            PhotoService photoService,
            SubmissionProperties properties,
            EntryProperties entry,
            AiLimits limits,
            AiProperties ai,
            SubmissionEventLog events,
            Clock clock) {
        this.submissions = submissions;
        this.photoService = photoService;
        this.properties = properties;
        this.entry = entry;
        this.limits = limits;
        this.ai = ai;
        this.events = events;
        this.clock = clock;
    }

    /**
     * Stores the texts exactly as sent, and the already checked photo, before any analysis, and
     * queues the entry: all or nothing (FR-002, FR-003). The recipe ID is reserved now, so the
     * photo files are written where they will stay (research R4).
     */
    @Transactional
    public SubmissionResponse submit(UUID ownerId, EntryTexts texts, @Nullable ProcessedPhoto photo) {
        EntryRules.require(texts, entry.maxCharacters());
        UUID id = UUID.randomUUID();
        UUID recipeId = UUID.randomUUID();
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        submissions.insert(id, ownerId, texts, recipeId, now);
        if (photo != null) {
            photoService.attachToNewSubmission(ownerId, id, recipeId, photo, now);
        }
        events.record(Event.SUBMITTED, id, ownerId, null, null);
        return toResponse(ownerId, owned(id, ownerId));
    }

    @Transactional(readOnly = true)
    public SubmissionResponse get(UUID ownerId, UUID id) {
        return toResponse(ownerId, owned(id, ownerId));
    }

    /** The owner's unfinished entries, newest first, one page. */
    @Transactional(readOnly = true)
    public SubmissionPage list(UUID ownerId, int page, int size) {
        List<FieldError> errors = new ArrayList<>();
        if (page < 0) {
            errors.add(new FieldError("page", RecipeContentRules.OUT_OF_RANGE, "Use a page number of 0 or more."));
        }
        if (size < 1 || size > PAGE_SIZE_MAX) {
            errors.add(new FieldError(
                    "size", RecipeContentRules.OUT_OF_RANGE, "Use a page size from 1 to " + PAGE_SIZE_MAX + "."));
        }
        if (!errors.isEmpty()) {
            throw new ValidationFailedException(errors);
        }
        List<SubmissionRepository.ListRow> rows = submissions.pageOpen(ownerId, page, size);
        boolean hasMore = rows.size() > size;
        List<SubmissionPage.Item> items = rows.stream()
                .limit(size)
                .map(row -> new SubmissionPage.Item(
                        row.id(),
                        row.status(),
                        row.title(),
                        row.photoId() == null
                                ? null
                                : RecipePhoto.of(row.photoId(), row.photoWidth(), row.photoHeight()),
                        row.createdAt()))
                .toList();
        return new SubmissionPage(items, page, size, hasMore);
    }

    /**
     * Refuses, before a photo is processed, an edit that {@link #update} would refuse anyway, so
     * nobody can make the server decode images for an entry they cannot change (008 FR-014).
     */
    @Transactional(readOnly = true)
    public void requireEditable(UUID ownerId, UUID id, int version) {
        SubmissionRow row = owned(id, ownerId);
        if (lockReason(row) != null || row.version() != version) {
            throw notEditable(row);
        }
    }

    /**
     * Changes the texts and the photo together (FR-013–FR-015, research R2, R7). The conditional
     * update decides, and locks the entry, so the analysis never starts in the middle of an edit.
     */
    @Transactional
    public SubmissionResponse update(
            UUID ownerId, UUID id, EntryTexts texts, int version, boolean removePhoto, @Nullable ProcessedPhoto photo) {
        EntryRules.require(texts, entry.maxCharacters());
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        if (submissions.updateEntry(id, ownerId, texts, version, properties.maxRetries(), now) != 1) {
            throw notEditable(owned(id, ownerId));
        }
        SubmissionRow row = owned(id, ownerId);
        if (photo != null) {
            photoService.replaceOnSubmission(ownerId, id, row.plannedRecipeId(), photo, now);
        } else if (removePhoto) {
            photoService.removeFromSubmission(ownerId, id, row.plannedRecipeId());
        }
        events.record(Event.ENTRY_EDITED, id, ownerId, null, null);
        return toResponse(ownerId, row);
    }

    /**
     * Permanently removes a waiting or failed entry with its attempts and photo (FR-024, research
     * R8). The photo files go after commit.
     */
    @Transactional
    public void delete(UUID ownerId, UUID id) {
        SubmissionStatus status = submissions.lockOwned(id, ownerId).orElseThrow(SubmissionNotFoundException::new);
        SubmissionRow row = owned(id, ownerId);
        if (status == SubmissionStatus.PROCESSING || status == SubmissionStatus.SAVED) {
            throw notEditable(row);
        }
        photoService.removeFromSubmission(ownerId, id, row.plannedRecipeId());
        if (submissions.deleteOpen(id, ownerId) != 1) {
            // Cannot happen while the row is locked.
            throw new IllegalStateException("Locked entry was not deleted");
        }
        events.record(Event.ENTRY_DELETED, id, ownerId, null, null);
    }

    /** Why an entry cannot be changed: its status, its retry limit, or a stale version. */
    private RuntimeException notEditable(SubmissionRow row) {
        return switch (row.status()) {
            case PROCESSING -> new SubmissionLockedException(row.status());
            case SAVED -> new SubmissionAlreadySavedException(row.recipeId());
            case FAILED ->
                RetryPolicy.of(properties).limitReached(row.retryCount())
                        ? new RetryLimitReachedException()
                        : new SubmissionVersionConflictException();
            case PENDING_ANALYSIS -> new SubmissionVersionConflictException();
        };
    }

    /** Result of a retry request: accepted now, or the submission was already queued. */
    public record RetryOutcome(boolean accepted, SubmissionResponse submission) {}

    /**
     * Owner retry. One conditional update decides; when it changes nothing the row is re-read to
     * report why, or the current state if a simultaneous retry already won.
     */
    @Transactional
    public RetryOutcome retry(UUID ownerId, UUID id) {
        Instant now = clock.instant();
        if (owned(id, ownerId).status() == SubmissionStatus.FAILED) {
            requireWithinLimits(ownerId, id, now);
        }
        if (submissions.retry(id, ownerId, now, properties.retryCooldown(), properties.maxRetries()) == 1) {
            SubmissionRow row = owned(id, ownerId);
            events.record(Event.RETRY_REQUESTED, id, ownerId, null, null);
            return new RetryOutcome(true, toResponse(ownerId, row));
        }
        SubmissionRow row = owned(id, ownerId);
        switch (row.status()) {
            case PENDING_ANALYSIS, PROCESSING -> {
                return new RetryOutcome(false, toResponse(ownerId, row));
            }
            case SAVED -> {
                events.record(Event.RETRY_REFUSED, id, ownerId, null, null);
                throw new SubmissionStatusConflictException(row.status());
            }
            case FAILED -> {
                events.record(Event.RETRY_REFUSED, id, ownerId, null, null);
                RetryPolicy policy = RetryPolicy.of(properties);
                if (policy.limitReached(row.retryCount())) {
                    throw new RetryLimitReachedException();
                }
                long wait = policy.secondsUntilAvailable(row.lastFailedAt(), now);
                throw new RetryNotYetAvailableException(Math.max(1, wait));
            }
            default -> throw new IllegalStateException("Unknown status " + row.status());
        }
    }

    /** Refuses a retry that the analysis would only turn down again (012 FR-012, FR-013a). */
    private void requireWithinLimits(UUID ownerId, UUID id, Instant now) {
        requireConfigured(ownerId, id);
        requireBudget(ownerId, id, now);
        AiLimits.DailyState daily = limits.dailyState(ownerId);
        Instant availableAt = daily.availableAt();
        if (availableAt != null) {
            events.record(Event.RETRY_REFUSED, id, ownerId, null, null);
            throw new DailyAnalysisLimitReachedException(
                    daily.limit(), availableAt, Math.max(1, RetryPolicy.secondsUntil(availableAt, now)));
        }
    }

    /** Refuses a retry while no analyzer could run it (014 FR-005). */
    private void requireConfigured(UUID actorId, UUID id) {
        if (!ai.configured()) {
            events.record(Event.RETRY_REFUSED, id, actorId, null, null);
            throw new AnalysisNotConfiguredException();
        }
    }

    private void requireBudget(UUID actorId, UUID id, Instant now) {
        AiLimits.BudgetState budget = limits.budgetState();
        if (budget.reached()) {
            events.record(Event.RETRY_REFUSED, id, actorId, null, null);
            throw new AnalysisPausedException(
                    budget.resumesAt(), Math.max(1, RetryPolicy.secondsUntil(budget.resumesAt(), now)));
        }
    }

    /**
     * Administrator retry of anyone's failed submission (009 FR-015, FR-016, research R5). The
     * owner's cooldown and limit do not apply. The row is locked before its status is read, so the
     * answer always matches the status the decision was made on.
     *
     * @return true if accepted now, false if it was already waiting or being analysed
     * @throws SubmissionNotFoundException if unknown or saved
     */
    @Transactional
    public boolean adminRetry(UUID adminId, UUID id) {
        SubmissionStatus status = submissions.lockForAdmin(id).orElseThrow(SubmissionNotFoundException::new);
        requireConfigured(adminId, id);
        requireBudget(adminId, id, clock.instant());
        switch (status) {
            case PENDING_ANALYSIS, PROCESSING -> {
                return false;
            }
            case SAVED -> throw new SubmissionStatusConflictException(status);
            case FAILED -> {
                if (submissions.adminRetry(id, adminId, clock.instant()) != 1) {
                    // Cannot happen while the row is locked; never report a failed submission as queued.
                    throw new IllegalStateException("Locked failed submission was not updated");
                }
                events.record(Event.ADMIN_RETRY_REQUESTED, id, adminId, null, null);
                return true;
            }
            default -> throw new IllegalStateException("Unknown status " + status);
        }
    }

    private SubmissionRow owned(UUID id, UUID ownerId) {
        return submissions.findOwned(id, ownerId).orElseThrow(SubmissionNotFoundException::new);
    }

    private SubmissionResponse.@Nullable LockReason lockReason(SubmissionRow row) {
        return switch (row.status()) {
            case PENDING_ANALYSIS -> null;
            case PROCESSING -> SubmissionResponse.LockReason.ANALYSING;
            case FAILED ->
                RetryPolicy.of(properties).limitReached(row.retryCount())
                        ? SubmissionResponse.LockReason.RETRY_LIMIT_REACHED
                        : null;
            case SAVED -> SubmissionResponse.LockReason.SAVED;
        };
    }

    /** The API view of a row (contracts/submissions-api.md). */
    private SubmissionResponse toResponse(UUID ownerId, SubmissionRow row) {
        SubmissionResponse.Failure failure = null;
        SubmissionResponse.Retry retry = null;
        if (row.status() == SubmissionStatus.FAILED && row.lastFailureCategory() != null) {
            failure = new SubmissionResponse.Failure(row.lastFailureCategory().userKind());
            AiLimits.BudgetState budget = limits.budgetState();
            RetryPolicy.State state = RetryPolicy.of(properties)
                    .state(
                            ai.configured(),
                            row.retryCount(),
                            row.lastFailedAt(),
                            clock.instant(),
                            budget.reached() ? budget.resumesAt() : null,
                            limits.dailyState(ownerId).availableAt());
            retry = new SubmissionResponse.Retry(
                    state.allowed(),
                    state.availableInSeconds(),
                    state.blockedBy(),
                    state.retriesUsed(),
                    state.maxRetries());
        }
        SubmissionResponse.LockReason lockReason = lockReason(row);
        return new SubmissionResponse(
                row.id(),
                row.status(),
                row.title(),
                row.ingredients(),
                row.method(),
                row.version(),
                photoService.photoOfSubmission(row.id()),
                row.createdAt(),
                row.statusChangedAt(),
                lockReason == null,
                lockReason,
                failure,
                retry,
                row.status() == SubmissionStatus.SAVED ? row.recipeId() : null);
    }
}
