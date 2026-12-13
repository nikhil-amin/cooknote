package com.nikhilamin.cooknote.photo;

import com.nikhilamin.cooknote.account.AccountPrincipal;
import com.nikhilamin.cooknote.photo.PhotoErrors.PhotoNotFoundException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * Recipe photo images (contracts/photos-api.md {@code GET /photos/…}). Open to everyone; the
 * service decides at every request whether the caller may see the recipe (FR-013, research R10).
 */
@RestController
@Tag(name = "Photos", description = "Recipe photo images")
public class PhotoController {

    static final MediaType IMAGE_WEBP = MediaType.parseMediaType("image/webp");

    private final PhotoService service;

    public PhotoController(PhotoService service) {
        this.service = service;
    }

    @GetMapping("/api/v1/photos/{photoId}/{variant}")
    @Operation(
            summary = "A recipe photo",
            description = "The display (at most 1600 px) or thumbnail (at most 400 px) version, in WebP. Served"
                    + " to anyone while the recipe is public and to its owner while it is private; otherwise"
                    + " 404 PHOTO_NOT_FOUND, exactly as for an unknown photo (FR-013, FR-023).")
    @ApiResponse(
            responseCode = "200",
            content = @Content(mediaType = "image/webp", schema = @Schema(type = "string", format = "binary")))
    public ResponseEntity<byte[]> get(
            @PathVariable("photoId") String photoId,
            @Parameter(description = "display or thumbnail") @PathVariable("variant") String variant,
            @Parameter(hidden = true) @AuthenticationPrincipal @Nullable AccountPrincipal principal) {
        ServedPhoto photo = service.serve(parse(photoId), variant, principal == null ? null : principal.id());
        // No ETag or Last-Modified: every photo version has its own address and never changes.
        return ResponseEntity.ok()
                .contentType(IMAGE_WEBP)
                .contentLength(photo.bytes().length)
                .header(HttpHeaders.CACHE_CONTROL, photo.cacheControl())
                .body(photo.bytes());
    }

    /** A malformed ID cannot name a photo: 404 like an unknown one. */
    private static UUID parse(String id) {
        try {
            UUID uuid = UUID.fromString(id);
            if (!uuid.toString().equalsIgnoreCase(id)) {
                throw new PhotoNotFoundException();
            }
            return uuid;
        } catch (IllegalArgumentException ex) {
            throw new PhotoNotFoundException();
        }
    }
}
