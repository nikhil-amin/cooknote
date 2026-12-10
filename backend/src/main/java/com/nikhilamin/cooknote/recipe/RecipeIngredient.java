package com.nikhilamin.cooknote.recipe;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import org.jspecify.annotations.Nullable;

/** One ingredient row of a recipe (data-model.md recipe_ingredient.*). Order is the list position. */
@Embeddable
public class RecipeIngredient {

    @Column(name = "name", nullable = false, length = 200)
    private String name;

    /** As written by the user, e.g. "two", "a little", "1/2" (FR-AI-05). */
    @Column(name = "quantity", length = 100)
    private @Nullable String quantity;

    /** As written, e.g. "tbsp", "cloves", "lemon-sized". */
    @Column(name = "unit", length = 100)
    private @Nullable String unit;

    protected RecipeIngredient() {}

    public RecipeIngredient(String name, @Nullable String quantity, @Nullable String unit) {
        this.name = name;
        this.quantity = quantity;
        this.unit = unit;
    }

    public String getName() {
        return name;
    }

    public @Nullable String getQuantity() {
        return quantity;
    }

    public @Nullable String getUnit() {
        return unit;
    }

    @Override
    public String toString() {
        return "RecipeIngredient[]"; // user content stays out of logs (FR-028)
    }
}
