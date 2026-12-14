package com.nikhilamin.cooknote.submission;

import com.nikhilamin.cooknote.account.AccountPrincipal;
import com.nikhilamin.cooknote.photo.PhotoService;
import com.nikhilamin.cooknote.photo.ProcessedPhoto;
import com.nikhilamin.cooknote.shared.web.FieldError;
import com.nikhilamin.cooknote.shared.web.ValidationFailedException;
import com.nikhilamin.cooknote.submission.SubmissionErrors.SubmissionNotFoundException;
import com.nikhilamin.cooknote.submission.analysis.AiProperties;
import com.nikhilamin.cooknote.submission.dto.SubmissionPage;
import com.nikhilamin.cooknote.submission.dto.SubmissionResponse;
import com.nikhilamin.cooknote.submission.dto.SubmissionSettingsResponse;
import com.nikhilamin.cooknote.submission.dto.SubmitRequest;
import com.nikhilamin.cooknote.submission.dto.UpdateEntryRequest;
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
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * The signed-in user's unfinished recipes (010 contracts/submissions-api.md). Every endpoint acts
 * on the caller's own entries only; others' and unknown IDs are 404.
 */
@RestController
@RequestMapping("/api/v1/submissions")
@Tag(name = "Submissions", description = "Add a recipe in your own words, follow its analysis, edit or delete it")
public class SubmissionController {

    private final SubmissionService service;
    private final PhotoService photoService;

    private final EntryProperties entry;
    private final AiProperties ai;

    public SubmissionController(
            SubmissionService service, PhotoService photoService, EntryProperties entry, AiProperties ai) {
        this.service = service;
        this.photoService = photoService;
        this.entry = entry;
        this.ai = ai;
    }

    @GetMapping(path = "/settings", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            summary = "Get the entry settings",
            description =
                    "The total character limit, whether AI analysis is set up, the provider the texts are sent to, if any, and whether a local model analyses them.")
    public ResponseEntity<SubmissionSettingsResponse> settings() {
        return noStore(
                HttpStatus.OK,
                new SubmissionSettingsResponse(
                        entry.maxCharacters(),
                        ai.configured(),
                        ai.configured() && !ai.local() ? ai.providerName() : null,
                        ai.configured() && ai.local()));
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            summary = "Add recipe",
            description = "Title, ingredients and method, all required. Stores them exactly as sent and queues"
                    + " them for analysis; a valid analysis saves a private recipe.")
    public ResponseEntity<SubmissionResponse> submit(
            @RequestBody SubmitRequest body,
            @Parameter(hidden = true) @AuthenticationPrincipal AccountPrincipal principal) {
        return created(service.submit(principal.id(), texts(body), null));
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            summary = "Add recipe, with a photo",
            description = "Part entry (application/json): the same body as the JSON request. Part photo"
                    + " (optional): a still JPEG, PNG or WebP image of at most 5 MB. The texts and then the photo"
                    + " are checked first; if either is refused nothing is stored.")
    public ResponseEntity<SubmissionResponse> submitWithPhoto(
            @RequestPart(name = "entry", required = false) @Nullable SubmitRequest body,
            @RequestPart(name = "photo", required = false) @Nullable MultipartFile photo,
            @Parameter(hidden = true) @AuthenticationPrincipal AccountPrincipal principal) {
        if (body == null) {
            throw new ValidationFailedException(List.of(FieldError.required("entry")));
        }
        EntryTexts texts = texts(body);
        EntryRules.require(texts, entry.maxCharacters());
        // Image work happens before the transaction (008 research R8).
        ProcessedPhoto processed = photo == null ? null : photoService.process(photo);
        return created(service.submit(principal.id(), texts, processed));
    }

    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            summary = "List my unfinished recipes",
            description = "Waiting, processing and failed entries, newest first, paged.")
    public ResponseEntity<SubmissionPage> list(
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size,
            @Parameter(hidden = true) @AuthenticationPrincipal AccountPrincipal principal) {
        return noStore(HttpStatus.OK, service.list(principal.id(), page, size));
    }

    @GetMapping(path = "/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            summary = "Get one entry",
            description = "Texts, photo, status, whether it can be edited, and retry state.")
    public ResponseEntity<SubmissionResponse> get(
            @PathVariable("id") String id,
            @Parameter(hidden = true) @AuthenticationPrincipal AccountPrincipal principal) {
        return noStore(HttpStatus.OK, service.get(principal.id(), parse(id)));
    }

    @PutMapping(
            path = "/{id}",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            summary = "Save changes to a waiting or failed entry",
            description = "Part entry (application/json): title, ingredients, method, the loaded version and"
                    + " removePhoto. Part photo (optional) replaces the photo. A failed entry is queued again and"
                    + " uses one retry. Refused while processing, once saved, at the retry limit, or when the"
                    + " version is stale.")
    public ResponseEntity<SubmissionResponse> update(
            @PathVariable("id") String id,
            @RequestPart(name = "entry", required = false) @Nullable UpdateEntryRequest body,
            @RequestPart(name = "photo", required = false) @Nullable MultipartFile photo,
            @Parameter(hidden = true) @AuthenticationPrincipal AccountPrincipal principal) {
        UUID submissionId = parse(id);
        if (body == null) {
            throw new ValidationFailedException(List.of(FieldError.required("entry")));
        }
        EntryTexts texts = new EntryTexts(body.title(), body.ingredients(), body.method());
        boolean removePhoto = Boolean.TRUE.equals(body.removePhoto());
        List<FieldError> errors = new ArrayList<>(EntryRules.check(texts, entry.maxCharacters()));
        Integer version = body.version();
        if (version == null) {
            errors.add(FieldError.required("version"));
        }
        if (removePhoto && photo != null) {
            errors.add(new FieldError(
                    "removePhoto", FieldError.INVALID, "Choose a new photo or remove the photo, not both."));
        }
        if (!errors.isEmpty() || version == null) {
            throw new ValidationFailedException(errors);
        }
        ProcessedPhoto processed = null;
        if (photo != null) {
            // Only the owner's editable entry gets image work; update checks again atomically.
            service.requireEditable(principal.id(), submissionId, version);
            processed = photoService.process(photo);
        }
        return noStore(
                HttpStatus.OK, service.update(principal.id(), submissionId, texts, version, removePhoto, processed));
    }

    @DeleteMapping(path = "/{id}")
    @Operation(
            summary = "Delete a waiting or failed entry",
            description = "Permanently removes the texts, the photo and the analysis attempts.")
    public ResponseEntity<Void> delete(
            @PathVariable("id") String id,
            @Parameter(hidden = true) @AuthenticationPrincipal AccountPrincipal principal) {
        service.delete(principal.id(), parse(id));
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    @PostMapping(path = "/{id}/retry", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            summary = "Retry Analysis of a failed submission",
            description = "202 when accepted, 200 when already queued; refused during the cooldown or at the limit.")
    public ResponseEntity<SubmissionResponse> retry(
            @PathVariable("id") String id,
            @Parameter(hidden = true) @AuthenticationPrincipal AccountPrincipal principal) {
        SubmissionService.RetryOutcome outcome = service.retry(principal.id(), parse(id));
        return noStore(outcome.accepted() ? HttpStatus.ACCEPTED : HttpStatus.OK, outcome.submission());
    }

    private static EntryTexts texts(SubmitRequest body) {
        return new EntryTexts(body.title(), body.ingredients(), body.method());
    }

    private static ResponseEntity<SubmissionResponse> created(SubmissionResponse created) {
        return ResponseEntity.created(URI.create("/api/v1/submissions/" + created.id()))
                .cacheControl(CacheControl.noStore())
                .body(created);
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
