package com.nikhilamin.cooknote.profile;

import com.nikhilamin.cooknote.profile.dto.ProfileRecipesPage;
import com.nikhilamin.cooknote.profile.dto.ProfileSummary;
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
 * Public profiles (007 contracts/profiles-api.md). No sign-in is needed, and the caller is never
 * looked at: everyone, the profile's owner included, gets the same answer. Nothing may be cached,
 * so a recipe made private leaves the profile at once.
 */
@RestController
@RequestMapping("/api/v1/public/profiles")
@Tag(name = "Profiles", description = "Public user profiles, open to everyone without signing in")
public class ProfileController {

    private final ProfileService service;

    public ProfileController(ProfileService service) {
        this.service = service;
    }

    @GetMapping(path = "/{username}", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            summary = "View a user's profile",
            description = "No sign-in needed. The username, in any letter case, and the number of published"
                    + " recipes. Unknown, deleted and malformed addresses are all 404 (007 FR-001–FR-007).")
    public ResponseEntity<ProfileSummary> summary(@PathVariable("username") String username) {
        return noStore(service.summary(username));
    }

    @GetMapping(path = "/{username}/recipes", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            summary = "List a user's published recipes",
            description = "No sign-in needed. Newest published first; pass nextCursor back as cursor for the"
                    + " next page (007 FR-004, FR-005).")
    public ResponseEntity<ProfileRecipesPage> recipes(
            @PathVariable("username") String username,
            @RequestParam(name = "cursor", required = false) @Nullable String cursor,
            @RequestParam(name = "size", required = false) @Nullable Integer size) {
        return noStore(service.recipes(username, cursor, size));
    }

    private static <T> ResponseEntity<T> noStore(T body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }
}
