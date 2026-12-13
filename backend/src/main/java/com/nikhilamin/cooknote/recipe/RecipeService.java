package com.nikhilamin.cooknote.recipe;

import com.nikhilamin.cooknote.recipe.RecipeErrors.RecipeNotFoundException;
import com.nikhilamin.cooknote.recipe.RecipeErrors.RecipeVersionConflictException;
import com.nikhilamin.cooknote.recipe.dto.RecipePage;
import com.nikhilamin.cooknote.recipe.dto.RecipeResponse;
import com.nikhilamin.cooknote.recipe.dto.RecipeSummary;
import com.nikhilamin.cooknote.recipe.dto.RecipeUpdateRequest;
import com.nikhilamin.cooknote.recipe.dto.RecipeVisibilityRequest;
import com.nikhilamin.cooknote.recipe.dto.RecipeVisibilityResponse;
import com.nikhilamin.cooknote.shared.web.FieldError;
import com.nikhilamin.cooknote.shared.web.ValidationFailedException;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Recipe use cases. A recipe is created only from a validated analysis of its owner's texts, and
 * starts private (010 FR-007, FR-008); its owner can then find, view, edit, publish and delete it. Every lookup includes the owner (004
 * research R7).
 */
@Service
public class RecipeService {

    private final RecipeRepository recipes;
    private final RecipeQueryRepository queries;
    private final ApplicationEventPublisher publisher;
    private final RecipeEventLog events;
    private final Clock clock;
    private final TransactionTemplate transaction;

    public RecipeService(
            RecipeRepository recipes,
            RecipeQueryRepository queries,
            ApplicationEventPublisher publisher,
            RecipeEventLog events,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.recipes = recipes;
        this.queries = queries;
        this.publisher = publisher;
        this.events = events;
        this.clock = clock;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /**
     * Stores the private recipe of a successful analysis under the ID reserved for it (010 research
     * R3). Joins the caller's transaction; content that breaks a rule rolls it back.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void createFromAnalysis(
            UUID ownerId, UUID submissionId, UUID recipeId, RecipeContent analysed, Instant now) {
        RecipeContent content = RecipeContentRules.normalise(analysed);
        List<FieldError> errors = RecipeContentRules.validate(content, RecipeContentRules.Mode.SAVE);
        if (!errors.isEmpty()) {
            throw new ValidationFailedException(errors);
        }
        recipes.saveAndFlush(Recipe.create(recipeId, ownerId, submissionId, content, now));
    }

    /** One page of the owner's recipes (004 FR-001–FR-005). */
    @Transactional(readOnly = true)
    public RecipePage list(RecipeListQuery query) {
        List<RecipeSummary> rows = queries.page(query);
        boolean hasMore = rows.size() > query.size();
        return new RecipePage(hasMore ? rows.subList(0, query.size()) : rows, query.page(), query.size(), hasMore);
    }

    @Transactional(readOnly = true)
    public RecipeResponse get(UUID ownerId, UUID id) {
        Recipe recipe = recipes.findByIdAndOwnerId(id, ownerId).orElseThrow(RecipeNotFoundException::new);
        return RecipeResponse.from(recipe, queries.photoOf(id).orElse(null));
    }

    /**
     * Refuses another user's or an unknown recipe before an upload is processed, so nobody can make
     * the server decode images for a recipe that is not theirs (008 FR-014). The photo change itself
     * checks again under the row lock ({@link #lockOwnedForPhotoChange}).
     */
    @Transactional(readOnly = true)
    public void requireOwned(UUID ownerId, UUID id) {
        if (!recipes.existsByIdAndOwnerId(id, ownerId)) {
            throw new RecipeNotFoundException();
        }
    }

    /**
     * Locks the owner's recipe row for a photo change (008 research R9), so photo changes, visibility
     * changes and deletion of the recipe run one after the other (ADR-0011). Another user's or an
     * unknown recipe is {@code RECIPE_NOT_FOUND}, like every other owner lookup.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockOwnedForPhotoChange(UUID ownerId, UUID id) {
        recipes.findByIdAndOwnerIdForUpdate(id, ownerId).orElseThrow(RecipeNotFoundException::new);
    }

    /**
     * Records that the recipe changed without making it a new version, so an edit opened before a
     * photo change still saves (008 FR-004). Call after {@link #lockOwnedForPhotoChange}.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void touchUpdatedAt(UUID id, Instant now) {
        queries.setUpdatedAt(id, now);
    }

    /**
     * Replaces the recipe's content if it is still at the version the caller loaded (004 research
     * R5). The version column also stops two edits that both pass that check at the same time.
     */
    public RecipeResponse update(UUID ownerId, UUID id, RecipeUpdateRequest request) {
        try {
            RecipeResponse updated = transaction.execute(status -> applyUpdate(ownerId, id, request));
            events.record(RecipeEventLog.Event.RECIPE_UPDATED, id, ownerId);
            return updated;
        } catch (OptimisticLockingFailureException ex) {
            // Someone else's change committed first. If it was a deletion, say so.
            if (recipes.findByIdAndOwnerId(id, ownerId).isEmpty()) {
                throw new RecipeNotFoundException();
            }
            throw conflict(ownerId, id);
        }
    }

    private RecipeResponse applyUpdate(UUID ownerId, UUID id, RecipeUpdateRequest request) {
        Recipe recipe = recipes.findByIdAndOwnerId(id, ownerId).orElseThrow(RecipeNotFoundException::new);
        // Checked before the fields: the user must reload before fixing them.
        if (request.version() != null && !request.version().equals(recipe.getVersion())) {
            throw conflict(ownerId, id);
        }
        List<FieldError> errors = new ArrayList<>();
        RecipeContent content = RecipeContentRules.normalise(request.toContent(errors));
        errors.addAll(RecipeContentRules.validate(content, RecipeContentRules.Mode.SAVE));
        if (request.version() == null) {
            errors.add(FieldError.required("version"));
        }
        if (!errors.isEmpty()) {
            throw new ValidationFailedException(errors);
        }
        // The database keeps microseconds; the response must match what a later read returns.
        recipe.update(content, clock.instant().truncatedTo(ChronoUnit.MICROS));
        return RecipeResponse.from(
                recipes.saveAndFlush(recipe), queries.photoOf(id).orElse(null));
    }

    private RecipeVersionConflictException conflict(UUID ownerId, UUID id) {
        events.record(RecipeEventLog.Event.RECIPE_UPDATE_CONFLICT, id, ownerId);
        return new RecipeVersionConflictException();
    }

    /**
     * Makes the owner's recipe public or private (005 FR-002–FR-004, research R3). One transaction
     * under a row lock (ADR-0011) writes only the visibility and published time, so the content,
     * version and updated time stay. Asking for the current visibility changes nothing.
     */
    public RecipeVisibilityResponse changeVisibility(UUID ownerId, UUID id, RecipeVisibilityRequest request) {
        List<FieldError> errors = new ArrayList<>();
        RecipeVisibility requested = RecipeVisibility.parse(request.visibility(), errors);
        if (requested == null) {
            throw new ValidationFailedException(errors);
        }
        VisibilityChange change = transaction.execute(status -> applyVisibility(ownerId, id, requested));
        events.record(change.event(), id, ownerId);
        return change.response();
    }

    private record VisibilityChange(RecipeVisibilityResponse response, RecipeEventLog.Event event) {}

    private VisibilityChange applyVisibility(UUID ownerId, UUID id, RecipeVisibility requested) {
        Recipe recipe = recipes.findByIdAndOwnerIdForUpdate(id, ownerId).orElseThrow(RecipeNotFoundException::new);
        if (recipe.getVisibility() == requested) {
            return new VisibilityChange(
                    new RecipeVisibilityResponse(id, requested, recipe.getPublishedAt()),
                    RecipeEventLog.Event.RECIPE_VISIBILITY_UNCHANGED);
        }
        boolean publishing = requested == RecipeVisibility.PUBLIC;
        Instant publishedAt = publishing ? clock.instant().truncatedTo(ChronoUnit.MICROS) : null;
        queries.setVisibility(id, ownerId, requested, publishedAt);
        if (!publishing) {
            // Listeners remove what other users kept of it, in this transaction (006 FR-011).
            publisher.publishEvent(new RecipeMadePrivate(id, ownerId));
        }
        return new VisibilityChange(
                new RecipeVisibilityResponse(id, requested, publishedAt),
                publishing ? RecipeEventLog.Event.RECIPE_PUBLISHED : RecipeEventLog.Event.RECIPE_MADE_PRIVATE);
    }

    /**
     * Permanently deletes the recipe, then lets listeners remove what belongs to it, all in one
     * transaction (004 FR-015, research R6). A simultaneous second delete waits for the row lock
     * and then finds nothing.
     */
    public void delete(UUID ownerId, UUID id) {
        transaction.executeWithoutResult(status -> {
            Recipe recipe = recipes.findByIdAndOwnerIdForUpdate(id, ownerId).orElseThrow(RecipeNotFoundException::new);
            recipes.delete(recipe);
            // The recipe references its submission, so it must be gone before listeners delete that.
            recipes.flush();
            publisher.publishEvent(new RecipeDeleted(id, ownerId, recipe.getSourceSubmissionId()));
        });
        events.record(RecipeEventLog.Event.RECIPE_DELETED, id, ownerId);
    }
}
