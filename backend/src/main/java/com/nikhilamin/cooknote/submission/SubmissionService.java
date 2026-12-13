package com.nikhilamin.cooknote.submission;

import com.nikhilamin.cooknote.photo.PhotoService;
import com.nikhilamin.cooknote.photo.ProcessedPhoto;
import com.nikhilamin.cooknote.recipe.Recipe;
import com.nikhilamin.cooknote.recipe.RecipeContent;
import com.nikhilamin.cooknote.recipe.RecipeContentRules;
import com.nikhilamin.cooknote.recipe.RecipeRepository;
import com.nikhilamin.cooknote.recipe.RecipeService;
import com.nikhilamin.cooknote.shared.web.FieldError;
import com.nikhilamin.cooknote.shared.web.ValidationFailedException;
import com.nikhilamin.cooknote.submission.SubmissionErrors.RetryLimitReachedException;
import com.nikhilamin.cooknote.submission.SubmissionErrors.RetryNotYetAvailableException;
import com.nikhilamin.cooknote.submission.SubmissionErrors.SubmissionAlreadySavedException;
import com.nikhilamin.cooknote.submission.SubmissionErrors.SubmissionNotFoundException;
import com.nikhilamin.cooknote.submission.SubmissionErrors.SubmissionStatusConflictException;
import com.nikhilamin.cooknote.submission.SubmissionEventLog.Event;
import com.nikhilamin.cooknote.submission.analysis.DraftValidator;
import com.nikhilamin.cooknote.submission.dto.SubmissionPage;
import com.nikhilamin.cooknote.submission.dto.SubmissionResponse;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Submission use cases for the owner: submit, read, list, retry and save (FR-001–FR-005,
 * FR-014–FR-017, FR-020–FR-026). Every operation is scoped to the signed-in owner; another
 * user's submission is answered exactly like an unknown one (research R14).
 */
@Service
public class SubmissionService {

    public static final int TEXT_MAX = 10_000;
    public static final int PAGE_SIZE_MAX = 50;

    static final String TEXT_TOO_LONG = "TEXT_TOO_LONG";
    static final String TEXT_INVALID = "TEXT_INVALID";

    private final SubmissionRepository submissions;
    private final RecipeService recipeService;
    private final PhotoService photoService;
    private final RecipeRepository recipes;
    private final SubmissionProperties properties;
    private final SubmissionEventLog events;
    private final Clock clock;

    public SubmissionService(
            SubmissionRepository submissions,
            RecipeService recipeService,
            PhotoService photoService,
            RecipeRepository recipes,
            SubmissionProperties properties,
            SubmissionEventLog events,
            Clock clock) {
        this.submissions = submissions;
        this.recipeService = recipeService;
        this.photoService = photoService;
        this.recipes = recipes;
        this.properties = properties;
        this.events = events;
        this.clock = clock;
    }

    /**
     * Stores the text exactly as sent, before any analysis (FR-002, FR-003, research R12). Blank,
     * too long (in code points) or unstorable text is refused and nothing is stored.
     */
    @Transactional
    public SubmissionResponse submit(UUID ownerId, String text) {
        List<FieldError> errors = checkText(text);
        if (!errors.isEmpty()) {
            throw new ValidationFailedException(errors);
        }
        UUID id = UUID.randomUUID();
        submissions.insert(id, ownerId, text, clock.instant());
        events.record(Event.SUBMITTED, id, ownerId, null, null);
        return toResponse(owned(id, ownerId));
    }

    static List<FieldError> checkText(String text) {
        if (text == null || text.isBlank()) {
            return List.of(new FieldError("text", FieldError.REQUIRED, "Describe your recipe before analysing it."));
        }
        if (text.codePoints()
                .anyMatch(cp -> cp == 0 || (cp >= Character.MIN_SURROGATE && cp <= Character.MAX_SURROGATE))) {
            return List.of(new FieldError(
                    "text", TEXT_INVALID, "The description contains a character that cannot be stored."));
        }
        if (RecipeContentRules.length(text) > TEXT_MAX) {
            return List.of(new FieldError("text", TEXT_TOO_LONG, "Use at most 10,000 characters."));
        }
        return List.of();
    }

    @Transactional(readOnly = true)
    public SubmissionResponse get(UUID ownerId, UUID id) {
        return toResponse(owned(id, ownerId));
    }

    /** The owner's open submissions, newest first, one page (FR-020). */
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
                .map(row -> new SubmissionPage.Item(row.id(), row.status(), row.createdAt(), row.textPreview()))
                .toList();
        return new SubmissionPage(items, page, size, hasMore);
    }

    /** Result of a retry request: accepted now, or the submission was already queued (FR-015). */
    public record RetryOutcome(boolean accepted, SubmissionResponse submission) {}

    /**
     * Owner retry (FR-015–FR-017). One conditional update decides; when it changes nothing the row
     * is re-read to report why, or the current state if a simultaneous retry already won.
     */
    @Transactional
    public RetryOutcome retry(UUID ownerId, UUID id) {
        Instant now = clock.instant();
        if (submissions.retry(id, ownerId, now, properties.retryCooldown(), properties.maxRetries()) == 1) {
            SubmissionRow row = owned(id, ownerId);
            events.record(Event.RETRY_REQUESTED, id, ownerId, null, null);
            return new RetryOutcome(true, toResponse(row));
        }
        SubmissionRow row = owned(id, ownerId);
        switch (row.status()) {
            case PENDING_ANALYSIS, PROCESSING -> {
                return new RetryOutcome(false, toResponse(row));
            }
            case ANALYSIS_READY, SAVED -> {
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

    /**
     * Administrator retry of anyone's failed submission (009 FR-015, FR-016, research R5). The
     * owner's cooldown and limit do not apply. The row is locked before its status is read, so the
     * answer always matches the status the decision was made on.
     *
     * @return true if accepted now, false if it was already waiting or being analysed
     * @throws SubmissionStatusConflictException if a draft is ready for review
     * @throws SubmissionNotFoundException if unknown or saved
     */
    @Transactional
    public boolean adminRetry(UUID adminId, UUID id) {
        SubmissionStatus status = submissions.lockForAdmin(id).orElseThrow(SubmissionNotFoundException::new);
        switch (status) {
            case PENDING_ANALYSIS, PROCESSING -> {
                return false;
            }
            case ANALYSIS_READY, SAVED -> throw new SubmissionStatusConflictException(status);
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

    /**
     * Saves the reviewed draft as a private recipe (FR-023, FR-024): one transaction moves the
     * submission to {@code SAVED} and only then creates the recipe; any validation problem rolls
     * both back. A second save finds no {@code ANALYSIS_READY} row and creates nothing (SC-004).
     */
    @Transactional
    public Recipe save(UUID ownerId, UUID id, RecipeContent reviewed, List<FieldError> requestErrors) {
        return save(ownerId, id, reviewed, requestErrors, null);
    }

    /**
     * As {@link #save(UUID, UUID, RecipeContent, List)}, and stores the already checked and converted
     * photo with the new recipe in the same transaction: all or nothing (008 FR-002, research R8).
     * Field errors are found before the recipe is created, so then no photo file is written.
     */
    @Transactional
    public Recipe save(
            UUID ownerId,
            UUID id,
            RecipeContent reviewed,
            List<FieldError> requestErrors,
            @Nullable ProcessedPhoto photo) {
        Instant now = clock.instant();
        if (submissions.markSaved(id, ownerId, now) == 0) {
            throw notSavable(id, owned(id, ownerId));
        }
        if (!requestErrors.isEmpty()) {
            List<FieldError> errors = new ArrayList<>(RecipeContentRules.validate(
                    RecipeContentRules.normalise(reviewed), null, RecipeContentRules.Mode.SAVE));
            errors.addAll(requestErrors);
            throw new ValidationFailedException(errors);
        }
        Recipe recipe = recipeService.createFromReview(ownerId, id, reviewed, now);
        if (photo != null) {
            photoService.attachToNewRecipe(ownerId, recipe.getId(), photo, now);
        }
        events.record(Event.RECIPE_SAVED, id, ownerId, null, null);
        return recipe;
    }

    /**
     * Refuses, before a photo is processed, a save that {@link #save} would refuse anyway: another
     * user's or an unknown submission, or one that is not ready for review (008 FR-014). Answers the
     * same errors as {@code save}, which checks again atomically.
     */
    @Transactional(readOnly = true)
    public void requireSavable(UUID ownerId, UUID id) {
        SubmissionRow row = owned(id, ownerId);
        if (row.status() != SubmissionStatus.ANALYSIS_READY) {
            throw notSavable(id, row);
        }
    }

    /** Why a submission that is not {@code ANALYSIS_READY} cannot be saved. */
    private RuntimeException notSavable(UUID id, SubmissionRow row) {
        if (row.status() == SubmissionStatus.SAVED) {
            UUID recipeId = row.recipeId() != null
                    ? row.recipeId()
                    : recipes.findBySourceSubmissionId(id).map(Recipe::getId).orElseThrow();
            return new SubmissionAlreadySavedException(recipeId);
        }
        return new SubmissionStatusConflictException(row.status());
    }

    private SubmissionRow owned(UUID id, UUID ownerId) {
        return submissions.findOwned(id, ownerId).orElseThrow(SubmissionNotFoundException::new);
    }

    /** The API view of a row (contracts/submissions-api.md). */
    public SubmissionResponse toResponse(SubmissionRow row) {
        SubmissionResponse.Failure failure = null;
        SubmissionResponse.Retry retry = null;
        if (row.status() == SubmissionStatus.FAILED && row.lastFailureCategory() != null) {
            failure = new SubmissionResponse.Failure(row.lastFailureCategory().userKind());
            RetryPolicy.State state =
                    RetryPolicy.of(properties).state(row.retryCount(), row.lastFailedAt(), clock.instant());
            retry = new SubmissionResponse.Retry(
                    state.allowed(), state.availableInSeconds(), state.retriesUsed(), state.maxRetries());
        }
        return new SubmissionResponse(
                row.id(),
                row.status(),
                row.originalText(),
                row.createdAt(),
                row.statusChangedAt(),
                failure,
                retry,
                row.status() == SubmissionStatus.ANALYSIS_READY && row.draftJson() != null
                        ? DraftValidator.fromStoredJson(row.draftJson())
                        : null,
                row.status() == SubmissionStatus.SAVED ? row.recipeId() : null);
    }

    /** The saved state after {@link #save}, read in a new transaction. */
    @Transactional(readOnly = true)
    public SubmissionResponse savedView(UUID ownerId, UUID id) {
        return get(ownerId, id);
    }
}
