package com.nikhilamin.cooknote.recipe;

import com.nikhilamin.cooknote.recipe.dto.ExplorePage;
import com.nikhilamin.cooknote.recipe.dto.PublicRecipeResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.jspecify.annotations.Nullable;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public recipes (005 contracts/public-recipes-api.md). No sign-in is needed, and the caller is
 * never looked at: everyone gets the same answer. Nothing may be cached, so a recipe made private
 * is gone at once (FR-006).
 */
@RestController
@RequestMapping("/api/v1/public/recipes")
@Tag(name = "Explore", description = "Public recipes, open to everyone without signing in")
public class PublicRecipeController {

    private final PublicRecipeService service;

    public PublicRecipeController(PublicRecipeService service) {
        this.service = service;
    }

    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            summary = "Explore public recipes",
            description = "No sign-in needed. Search by name and filter by classification. Newest published"
                    + " first; pass nextCursor back as cursor for the next page (005 FR-012–FR-018).")
    public ResponseEntity<ExplorePage> explore(
            @RequestParam(name = "q", required = false) @Nullable String q,
            @RequestParam(name = "classification", required = false) @Nullable String classification,
            @RequestParam(name = "cursor", required = false) @Nullable String cursor,
            @RequestParam(name = "size", required = false) @Nullable Integer size) {
        return noStore(service.explore(ExploreQuery.of(q, classification, cursor, size)));
    }

    @GetMapping(path = "/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            summary = "View a public recipe",
            description = "No sign-in needed. Private, unknown and deleted recipes are all 404 (005 FR-008–FR-010).")
    public ResponseEntity<PublicRecipeResponse> get(@PathVariable("id") String id) {
        return noStore(service.get(RecipeIds.parse(id)));
    }

    private static <T> ResponseEntity<T> noStore(T body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }
}
