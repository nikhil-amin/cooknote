package com.nikhilamin.cooknote.recipe;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A saved recipe (requirements §5, data-model.md recipe.*). It starts Private and only its owner
 * can publish it (005 FR-001, FR-002). Never serialized to the API.
 */
@Entity
@Table(name = "recipe")
public class Recipe {

    /** Stable identifier for future URLs (BR-02). */
    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "owner_id", nullable = false, updatable = false)
    private UUID ownerId;

    /** One recipe per submission (SC-004). */
    @Column(name = "source_submission_id", nullable = false, updatable = false)
    private UUID sourceSubmissionId;

    @Column(name = "name", nullable = false, length = 200)
    private String name;

    /** VEG or NON_VEG. */
    @Column(name = "classification", nullable = false, length = 10)
    private String classification;

    /** Null means "not specified" (BR-09, ADR-0009). */
    @Column(name = "prep_minutes")
    private @Nullable Integer prepMinutes;

    @Column(name = "cook_minutes")
    private @Nullable Integer cookMinutes;

    /** Free text as written (OD-09). */
    @Column(name = "servings", length = 100)
    private @Nullable String servings;

    @ElementCollection
    @CollectionTable(name = "recipe_ingredient", joinColumns = @JoinColumn(name = "recipe_id"))
    @OrderColumn(name = "position")
    private List<RecipeIngredient> ingredients = new ArrayList<>();

    @ElementCollection
    @CollectionTable(name = "recipe_step", joinColumns = @JoinColumn(name = "recipe_id"))
    @OrderColumn(name = "position")
    @Column(name = "text", nullable = false, length = 2000)
    private List<String> steps = new ArrayList<>();

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /**
     * PRIVATE or PUBLIC. Never written by an entity update, so an edit cannot revert a visibility
     * change; {@link RecipeQueryRepository#setVisibility} is the only writer (005 research R3).
     */
    @Column(name = "visibility", nullable = false, updatable = false, length = 10)
    private String visibility;

    /** When the recipe last became Public; null while Private (005 FR-003). */
    @Column(name = "published_at", updatable = false)
    private @Nullable Instant publishedAt;

    /** Optimistic lock (ADR-0011); null until first persisted, so Spring Data sees a new entity. */
    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    protected Recipe() {}

    /** A private recipe from validated and normalised content, with the ID reserved for it. */
    static Recipe create(UUID id, UUID ownerId, UUID sourceSubmissionId, RecipeContent content, Instant now) {
        Recipe recipe = new Recipe();
        recipe.id = id;
        recipe.ownerId = ownerId;
        recipe.sourceSubmissionId = sourceSubmissionId;
        recipe.createdAt = now;
        recipe.visibility = RecipeVisibility.PRIVATE.name();
        recipe.update(content, now);
        return recipe;
    }

    /**
     * Replaces every editable value with validated and normalised content (FR-009). The ID, owner,
     * source and creation time never change.
     */
    void update(RecipeContent content, Instant now) {
        name = content.name();
        classification = content.classification();
        prepMinutes = content.prepMinutes();
        cookMinutes = content.cookMinutes();
        servings = content.servings();
        ingredients.clear();
        content.ingredients().forEach(i -> ingredients.add(new RecipeIngredient(i.name(), i.quantity(), i.unit())));
        steps.clear();
        steps.addAll(content.steps());
        updatedAt = now;
    }

    /** Derived, never stored (BR-09): the sum when both times are set, otherwise {@code null}. */
    public @Nullable Integer totalMinutes() {
        return totalMinutes(prepMinutes, cookMinutes);
    }

    public static @Nullable Integer totalMinutes(@Nullable Integer prep, @Nullable Integer cook) {
        return prep == null || cook == null ? null : prep + cook;
    }

    public UUID getId() {
        return id;
    }

    public UUID getOwnerId() {
        return ownerId;
    }

    public UUID getSourceSubmissionId() {
        return sourceSubmissionId;
    }

    public String getName() {
        return name;
    }

    public String getClassification() {
        return classification;
    }

    public @Nullable Integer getPrepMinutes() {
        return prepMinutes;
    }

    public @Nullable Integer getCookMinutes() {
        return cookMinutes;
    }

    public @Nullable String getServings() {
        return servings;
    }

    public List<RecipeIngredient> getIngredients() {
        return List.copyOf(ingredients);
    }

    public List<String> getSteps() {
        return List.copyOf(steps);
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public RecipeVisibility getVisibility() {
        return RecipeVisibility.valueOf(visibility);
    }

    public @Nullable Instant getPublishedAt() {
        return publishedAt;
    }

    public Long getVersion() {
        return version;
    }

    @Override
    public String toString() {
        // No name or contents: entities can end up in log messages (FR-028).
        return "Recipe[id=" + id + "]";
    }
}
