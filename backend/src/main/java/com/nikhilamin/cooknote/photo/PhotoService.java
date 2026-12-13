package com.nikhilamin.cooknote.photo;

import com.nikhilamin.cooknote.photo.PhotoErrors.PhotoNotFoundException;
import com.nikhilamin.cooknote.photo.PhotoErrors.PhotoTooLargeException;
import com.nikhilamin.cooknote.photo.PhotoEventLog.Event;
import com.nikhilamin.cooknote.photo.PhotoRepository.PhotoRow;
import com.nikhilamin.cooknote.photo.PhotoRepository.ServingRow;
import com.nikhilamin.cooknote.photo.PhotoStorage.Variant;
import com.nikhilamin.cooknote.photo.dto.PhotoChangeResponse;
import com.nikhilamin.cooknote.recipe.RecipeService;
import com.nikhilamin.cooknote.recipe.dto.RecipePhoto;
import com.nikhilamin.cooknote.shared.web.ApiProblemException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

/**
 * Recipe photo use cases (FR-001 to FR-018): checking and converting uploads, attaching a photo to
 * a new recipe, adding, replacing and removing the photo of a saved recipe, and serving the images
 * to those who may see the recipe at that moment.
 *
 * <p>Image work runs before any transaction. Every change then locks the recipe row, writes the new
 * files before the row (ADR-0011), and leaves file removal to listeners that run after commit or
 * rollback ({@link PhotoFileCleanup}).
 */
@Service
public class PhotoService {

    private final PhotoValidator validator;
    private final PhotoProcessor processor;
    private final PhotoStorage storage;
    private final PhotoRepository photos;
    private final RecipeService recipes;
    private final ApplicationEventPublisher publisher;
    private final PhotoEventLog events;
    private final Supplier<UUID> photoIdGenerator;
    private final Clock clock;
    private final TransactionTemplate transaction;

    PhotoService(
            PhotoValidator validator,
            PhotoProcessor processor,
            PhotoStorage storage,
            PhotoRepository photos,
            RecipeService recipes,
            ApplicationEventPublisher publisher,
            PhotoEventLog events,
            Supplier<UUID> photoIdGenerator,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.validator = validator;
        this.processor = processor;
        this.storage = storage;
        this.photos = photos;
        this.recipes = recipes;
        this.publisher = publisher;
        this.events = events;
        this.photoIdGenerator = photoIdGenerator;
        this.clock = clock;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /**
     * Refuses another user's or an unknown recipe with {@code RECIPE_NOT_FOUND} before any image work
     * (FR-014). {@link #set} checks again under the row lock.
     */
    public void requireOwnedRecipe(UUID ownerId, UUID recipeId) {
        recipes.requireOwned(ownerId, recipeId);
    }

    /**
     * Checks the upload and makes its two WebP versions (research R3–R5). Nothing is stored. A
     * refusal is logged with its code and size only (research R16).
     */
    public ProcessedPhoto process(MultipartFile file) {
        try {
            if (file.getSize() > PhotoValidator.MAX_BYTES) {
                throw new PhotoTooLargeException();
            }
            byte[] bytes = file.getBytes();
            return processor.process(bytes, validator.validate(bytes, file.getContentType()));
        } catch (ApiProblemException ex) {
            events.rejected(ex.code(), file.getSize());
            throw ex;
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not read the uploaded photo", ex);
        }
    }

    /**
     * Stores the photo of a recipe created in the caller's transaction, when a draft is saved with a
     * photo (FR-002, research R8). If that transaction rolls back, the files are removed again.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public RecipePhoto attachToNewRecipe(UUID ownerId, UUID recipeId, ProcessedPhoto photo, Instant now) {
        UUID photoId = store(ownerId, recipeId, photo, now);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                events.record(Event.PHOTO_ADDED, recipeId, ownerId, photoId);
            }
        });
        return RecipePhoto.of(photoId, photo.width(), photo.height());
    }

    /**
     * Adds or replaces the owner's recipe photo (FR-003 to FR-005, research R9). One transaction
     * under the recipe row lock; the recipe's updated time changes, its version does not. A replaced
     * photo stops being served at commit, and its files are removed after.
     */
    public PhotoChangeResponse set(UUID ownerId, UUID recipeId, ProcessedPhoto photo) {
        Change change = transaction.execute(status -> {
            recipes.lockOwnedForPhotoChange(ownerId, recipeId);
            Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
            Optional<PhotoRow> previous = photos.findByRecipe(recipeId);
            previous.ifPresent(old -> release(ownerId, recipeId, old));
            UUID photoId = store(ownerId, recipeId, photo, now);
            recipes.touchUpdatedAt(recipeId, now);
            return new Change(
                    new PhotoChangeResponse(RecipePhoto.of(photoId, photo.width(), photo.height()), now),
                    photoId,
                    previous.isPresent() ? Event.PHOTO_REPLACED : Event.PHOTO_ADDED);
        });
        events.record(change.event(), recipeId, ownerId, change.photoId());
        return change.response();
    }

    private record Change(PhotoChangeResponse response, UUID photoId, Event event) {}

    /**
     * Removes the owner's recipe photo (FR-003, research R9). With no photo nothing changes, not even
     * the updated time.
     */
    public void remove(UUID ownerId, UUID recipeId) {
        Optional<PhotoRow> removed = transaction.execute(status -> {
            recipes.lockOwnedForPhotoChange(ownerId, recipeId);
            Optional<PhotoRow> previous = photos.findByRecipe(recipeId);
            previous.ifPresent(old -> {
                release(ownerId, recipeId, old);
                recipes.touchUpdatedAt(recipeId, clock.instant().truncatedTo(ChronoUnit.MICROS));
            });
            return previous;
        });
        if (removed != null) {
            removed.ifPresent(old -> events.record(Event.PHOTO_REMOVED, recipeId, ownerId, old.id()));
        }
    }

    /** Files first, then the row; the files go again if the transaction does not commit. */
    private UUID store(UUID ownerId, UUID recipeId, ProcessedPhoto photo, Instant now) {
        UUID photoId = photoIdGenerator.get();
        publisher.publishEvent(new PhotoFilesWritten(ownerId, recipeId, photoId));
        storage.write(ownerId, recipeId, photoId, photo);
        photos.insert(recipeId, photoId, photo.width(), photo.height(), now);
        return photoId;
    }

    /** The row goes now; the files after commit. */
    private void release(UUID ownerId, UUID recipeId, PhotoRow old) {
        photos.deleteByRecipe(recipeId);
        publisher.publishEvent(new PhotoFilesReleased(ownerId, recipeId, old.id()));
    }

    /**
     * One version of a photo, if the caller may see its recipe now: anyone when the recipe is public,
     * only its owner otherwise (FR-013, research R10). Every refusal is the same {@code
     * PHOTO_NOT_FOUND}, whatever the reason.
     */
    public ServedPhoto serve(UUID photoId, String variant, @Nullable UUID callerId) {
        Variant version = Variant.fromPathValue(variant).orElseThrow(PhotoNotFoundException::new);
        ServingRow row = photos.findForServing(photoId).orElseThrow(PhotoNotFoundException::new);
        if (!row.recipePublic() && !row.ownerId().equals(callerId)) {
            throw new PhotoNotFoundException();
        }
        byte[] bytes =
                storage.read(row.ownerId(), row.recipeId(), photoId, version).orElseThrow(PhotoNotFoundException::new);
        return new ServedPhoto(bytes, row.recipePublic() ? ServedPhoto.PUBLIC_CACHE : ServedPhoto.PRIVATE_CACHE);
    }
}
