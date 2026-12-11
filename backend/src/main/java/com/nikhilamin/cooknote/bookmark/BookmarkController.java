package com.nikhilamin.cooknote.bookmark;

import com.nikhilamin.cooknote.account.AccountPrincipal;
import com.nikhilamin.cooknote.bookmark.dto.BookmarkState;
import com.nikhilamin.cooknote.bookmark.dto.SavedPage;
import com.nikhilamin.cooknote.recipe.RecipeErrors.RecipeNotFoundException;
import com.nikhilamin.cooknote.recipe.RecipeIds;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The signed-in user's saved recipes (006 contracts/bookmarks-api.md). No endpoint takes a user ID:
 * each acts on the caller's own bookmarks.
 */
@RestController
@RequestMapping("/api/v1/bookmarks")
@Tag(name = "Saved recipes", description = "Save other users' public recipes and find them again")
public class BookmarkController {

    private final BookmarkService service;

    public BookmarkController(BookmarkService service) {
        this.service = service;
    }

    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            summary = "Saved recipes",
            description = "Newest saved first, with each recipe's current values; pass nextCursor back as cursor"
                    + " for the next page (006 FR-006–FR-008).")
    public ResponseEntity<SavedPage> list(
            @RequestParam(name = "cursor", required = false) @Nullable String cursor,
            @RequestParam(name = "size", required = false) @Nullable Integer size,
            @Parameter(hidden = true) @AuthenticationPrincipal AccountPrincipal principal) {
        return noStore(service.list(principal.id(), BookmarkListQuery.of(cursor, size)));
    }

    @GetMapping(path = "/{recipeId}", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Whether a recipe is saved", description = "For the caller only (006 FR-005).")
    public ResponseEntity<BookmarkState> state(
            @PathVariable("recipeId") String recipeId,
            @Parameter(hidden = true) @AuthenticationPrincipal AccountPrincipal principal) {
        UUID id = parse(recipeId);
        return noStore(id == null ? new BookmarkState(recipeId, false, null) : service.state(principal.id(), id));
    }

    @PutMapping(path = "/{recipeId}", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            summary = "Save a recipe",
            description = "Another user's public recipe only. Saving it again changes nothing (006 FR-001, FR-002).")
    public ResponseEntity<BookmarkState> save(
            @PathVariable("recipeId") String recipeId,
            @Parameter(hidden = true) @AuthenticationPrincipal AccountPrincipal principal) {
        return noStore(service.save(principal.id(), RecipeIds.parse(recipeId)));
    }

    @DeleteMapping(path = "/{recipeId}")
    @Operation(
            summary = "Remove a saved recipe",
            description = "Succeeds whether or not the caller had saved it. The recipe is untouched (006 FR-004).")
    public ResponseEntity<Void> remove(
            @PathVariable("recipeId") String recipeId,
            @Parameter(hidden = true) @AuthenticationPrincipal AccountPrincipal principal) {
        UUID id = parse(recipeId);
        if (id != null) {
            service.remove(principal.id(), id);
        }
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    /** {@code null} for a malformed ID, which no bookmark can have. */
    private static @Nullable UUID parse(String recipeId) {
        try {
            return RecipeIds.parse(recipeId);
        } catch (RecipeNotFoundException ex) {
            return null;
        }
    }

    private static <T> ResponseEntity<T> noStore(T body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }
}
