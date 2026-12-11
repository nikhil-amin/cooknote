package com.nikhilamin.cooknote.recipe;

import com.nikhilamin.cooknote.account.AccountPrincipal;
import com.nikhilamin.cooknote.recipe.dto.RecipePage;
import com.nikhilamin.cooknote.recipe.dto.RecipeResponse;
import com.nikhilamin.cooknote.recipe.dto.RecipeUpdateRequest;
import com.nikhilamin.cooknote.recipe.dto.RecipeVisibilityRequest;
import com.nikhilamin.cooknote.recipe.dto.RecipeVisibilityResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.jspecify.annotations.Nullable;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The signed-in user's saved recipes (contracts/recipes-api.md). Every endpoint acts on the
 * caller's own recipes only; others' and unknown IDs are 404 (FR-017).
 */
@RestController
@RequestMapping("/api/v1/recipes")
@Tag(name = "Recipes", description = "Find, view, edit and delete your saved recipes")
public class RecipeController {

    private final RecipeService service;

    public RecipeController(RecipeService service) {
        this.service = service;
    }

    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            summary = "My Recipes",
            description = "Search by name, filter by classification, sort and page (FR-001–FR-006).")
    public ResponseEntity<RecipePage> list(
            @RequestParam(name = "q", required = false) @Nullable String q,
            @RequestParam(name = "classification", required = false) @Nullable String classification,
            @RequestParam(name = "sort", required = false) @Nullable String sort,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size,
            @Parameter(hidden = true) @AuthenticationPrincipal AccountPrincipal principal) {
        return noStore(service.list(RecipeListQuery.of(principal.id(), q, classification, sort, page, size)));
    }

    @GetMapping(path = "/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Get one recipe", description = "Every field, in saved order (FR-007, FR-008).")
    public ResponseEntity<RecipeResponse> get(
            @PathVariable("id") String id,
            @Parameter(hidden = true) @AuthenticationPrincipal AccountPrincipal principal) {
        return noStore(service.get(principal.id(), RecipeIds.parse(id)));
    }

    @PutMapping(
            path = "/{id}",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            summary = "Edit a recipe",
            description = "Replaces the content. Refused with 409 if the recipe changed since it was loaded"
                    + " (FR-009–FR-012).")
    public ResponseEntity<RecipeResponse> update(
            @PathVariable("id") String id,
            @RequestBody RecipeUpdateRequest body,
            @Parameter(hidden = true) @AuthenticationPrincipal AccountPrincipal principal) {
        return noStore(service.update(principal.id(), RecipeIds.parse(id), body));
    }

    @PutMapping(
            path = "/{id}/visibility",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            summary = "Make a recipe public or private",
            description = "A public recipe appears in Explore and anyone with its link can see it. This is not"
                    + " an edit: the version and updated time stay (005 FR-002–FR-006).")
    public ResponseEntity<RecipeVisibilityResponse> changeVisibility(
            @PathVariable("id") String id,
            @RequestBody RecipeVisibilityRequest body,
            @Parameter(hidden = true) @AuthenticationPrincipal AccountPrincipal principal) {
        return noStore(service.changeVisibility(principal.id(), RecipeIds.parse(id), body));
    }

    @DeleteMapping(path = "/{id}")
    @Operation(
            summary = "Delete a recipe",
            description = "Permanently deletes the recipe and the submission it came from (FR-013–FR-015).")
    public ResponseEntity<Void> delete(
            @PathVariable("id") String id,
            @Parameter(hidden = true) @AuthenticationPrincipal AccountPrincipal principal) {
        service.delete(principal.id(), RecipeIds.parse(id));
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    private static <T> ResponseEntity<T> noStore(T body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }
}
