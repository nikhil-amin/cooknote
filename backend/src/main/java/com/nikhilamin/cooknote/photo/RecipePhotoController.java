package com.nikhilamin.cooknote.photo;

import com.nikhilamin.cooknote.account.AccountPrincipal;
import com.nikhilamin.cooknote.photo.dto.PhotoChangeResponse;
import com.nikhilamin.cooknote.recipe.RecipeIds;
import com.nikhilamin.cooknote.shared.web.FieldError;
import com.nikhilamin.cooknote.shared.web.ValidationFailedException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * The owner's recipe photo (contracts/photos-api.md {@code PUT} and {@code DELETE
 * /recipes/{id}/photo}). Others' and unknown recipes are {@code RECIPE_NOT_FOUND} (FR-014). A photo
 * change is not an edit: the recipe version stays (FR-004).
 */
@RestController
@RequestMapping("/api/v1/recipes/{id}/photo")
@Tag(name = "Recipes", description = "Find, view, edit and delete your saved recipes")
public class RecipePhotoController {

    private final PhotoService service;

    public RecipePhotoController(PhotoService service) {
        this.service = service;
    }

    @PutMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            summary = "Add or replace a recipe's photo",
            description = "One part, photo: a still JPEG, PNG or WebP image of at most 5 MB and 40 megapixels."
                    + " The previous photo, if any, stops being served at once (FR-003–FR-008).")
    public ResponseEntity<PhotoChangeResponse> set(
            @PathVariable("id") String id,
            @RequestPart(name = "photo", required = false) @Nullable MultipartFile photo,
            @Parameter(hidden = true) @AuthenticationPrincipal AccountPrincipal principal) {
        UUID recipeId = RecipeIds.parse(id);
        // Ownership before any image work: others' recipes cost the server nothing to refuse.
        service.requireOwnedRecipe(principal.id(), recipeId);
        if (photo == null) {
            throw new ValidationFailedException(List.of(FieldError.required("photo")));
        }
        ProcessedPhoto processed = service.process(photo);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(service.set(principal.id(), recipeId, processed));
    }

    @DeleteMapping
    @Operation(
            summary = "Remove a recipe's photo",
            description = "204 also when the recipe had no photo; then nothing changes (FR-003).")
    public ResponseEntity<Void> remove(
            @PathVariable("id") String id,
            @Parameter(hidden = true) @AuthenticationPrincipal AccountPrincipal principal) {
        service.remove(principal.id(), RecipeIds.parse(id));
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }
}
