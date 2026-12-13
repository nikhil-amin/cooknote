package com.nikhilamin.cooknote.submission;

import com.nikhilamin.cooknote.account.AccountPrincipal;
import com.nikhilamin.cooknote.photo.PhotoService;
import com.nikhilamin.cooknote.photo.ProcessedPhoto;
import com.nikhilamin.cooknote.recipe.Recipe;
import com.nikhilamin.cooknote.shared.web.FieldError;
import com.nikhilamin.cooknote.shared.web.ValidationFailedException;
import com.nikhilamin.cooknote.submission.SubmissionErrors.SubmissionNotFoundException;
import com.nikhilamin.cooknote.submission.dto.SaveRecipeRequest;
import com.nikhilamin.cooknote.submission.dto.SaveRecipeResponse;
import com.nikhilamin.cooknote.submission.dto.SubmissionPage;
import com.nikhilamin.cooknote.submission.dto.SubmissionResponse;
import com.nikhilamin.cooknote.submission.dto.SubmitRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * AI recipe submissions of the signed-in user (contracts/submissions-api.md). Every endpoint acts
 * on the caller's own submissions only; others' and unknown IDs are 404 (FR-026).
 */
@RestController
@RequestMapping("/api/v1/submissions")
@Tag(name = "Submissions", description = "Describe a recipe, follow its analysis, retry and save it")
public class SubmissionController {

    private final SubmissionService service;
    private final PhotoService photoService;

    public SubmissionController(SubmissionService service, PhotoService photoService) {
        this.service = service;
        this.photoService = photoService;
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            summary = "Analyse Recipe: submit a recipe description",
            description = "Stores the text exactly as sent and queues it for analysis (FR-001–FR-003).")
    public ResponseEntity<SubmissionResponse> submit(
            @RequestBody SubmitRequest body,
            @Parameter(hidden = true) @AuthenticationPrincipal AccountPrincipal principal) {
        SubmissionResponse created = service.submit(principal.id(), body.text());
        return ResponseEntity.created(URI.create("/api/v1/submissions/" + created.id()))
                .cacheControl(CacheControl.noStore())
                .body(created);
    }

    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            summary = "List my open submissions",
            description = "Pending, processing, failed and ready submissions, newest first, paged (FR-020).")
    public ResponseEntity<SubmissionPage> list(
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size,
            @Parameter(hidden = true) @AuthenticationPrincipal AccountPrincipal principal) {
        return noStore(HttpStatus.OK, service.list(principal.id(), page, size));
    }

    @GetMapping(path = "/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Get one submission", description = "Status, original text, retry state and draft.")
    public ResponseEntity<SubmissionResponse> get(
            @PathVariable("id") String id,
            @Parameter(hidden = true) @AuthenticationPrincipal AccountPrincipal principal) {
        return noStore(HttpStatus.OK, service.get(principal.id(), parse(id)));
    }

    @PostMapping(path = "/{id}/retry", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            summary = "Retry Analysis of a failed submission",
            description = "202 when accepted, 200 when already queued; refused during the cooldown or at the"
                    + " limit (FR-015–FR-017).")
    public ResponseEntity<SubmissionResponse> retry(
            @PathVariable("id") String id,
            @Parameter(hidden = true) @AuthenticationPrincipal AccountPrincipal principal) {
        SubmissionService.RetryOutcome outcome = service.retry(principal.id(), parse(id));
        return noStore(outcome.accepted() ? HttpStatus.ACCEPTED : HttpStatus.OK, outcome.submission());
    }

    @PostMapping(
            path = "/{id}/recipe",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            summary = "Save Recipe from a reviewed draft",
            description = "Creates one private recipe and marks the submission SAVED in one transaction"
                    + " (FR-022–FR-024).")
    public ResponseEntity<SaveRecipeResponse> save(
            @PathVariable("id") String id,
            @RequestBody SaveRecipeRequest body,
            @Parameter(hidden = true) @AuthenticationPrincipal AccountPrincipal principal) {
        UUID submissionId = parse(id);
        List<FieldError> requestErrors = new ArrayList<>();
        var content = body.toContent(requestErrors);
        Recipe recipe = service.save(principal.id(), submissionId, content, requestErrors);
        return noStore(
                HttpStatus.CREATED,
                new SaveRecipeResponse(recipe.getId(), service.savedView(principal.id(), submissionId)));
    }

    @PostMapping(
            path = "/{id}/recipe",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            summary = "Save Recipe from a reviewed draft, with a photo",
            description = "Part recipe (application/json): the same body as the JSON request. Part photo"
                    + " (optional): a still JPEG, PNG or WebP image of at most 5 MB. The photo is checked first;"
                    + " if it is refused nothing is saved. Otherwise the recipe and its photo are saved in one"
                    + " transaction (008 FR-002).")
    public ResponseEntity<SaveRecipeResponse> saveWithPhoto(
            @PathVariable("id") String id,
            @RequestPart(name = "recipe", required = false) @Nullable SaveRecipeRequest body,
            @RequestPart(name = "photo", required = false) @Nullable MultipartFile photo,
            @Parameter(hidden = true) @AuthenticationPrincipal AccountPrincipal principal) {
        UUID submissionId = parse(id);
        if (body == null) {
            throw new ValidationFailedException(List.of(FieldError.required("recipe")));
        }
        List<FieldError> requestErrors = new ArrayList<>();
        var content = body.toContent(requestErrors);
        ProcessedPhoto processed = null;
        if (photo != null) {
            // Only the owner's ready submission gets image work (FR-014); save checks again atomically.
            service.requireSavable(principal.id(), submissionId);
            // Image work happens before the save transaction, and a refused photo saves nothing (research R8).
            processed = photoService.process(photo);
        }
        Recipe recipe = service.save(principal.id(), submissionId, content, requestErrors, processed);
        return noStore(
                HttpStatus.CREATED,
                new SaveRecipeResponse(recipe.getId(), service.savedView(principal.id(), submissionId)));
    }

    /** A malformed ID cannot name a submission: 404 like an unknown one. */
    private static UUID parse(String id) {
        try {
            UUID uuid = UUID.fromString(id);
            if (!uuid.toString().equalsIgnoreCase(id)) {
                throw new SubmissionNotFoundException();
            }
            return uuid;
        } catch (IllegalArgumentException ex) {
            throw new SubmissionNotFoundException();
        }
    }

    private static <T> ResponseEntity<T> noStore(HttpStatus status, T body) {
        return ResponseEntity.status(status)
                .cacheControl(CacheControl.noStore())
                .body(body);
    }
}
