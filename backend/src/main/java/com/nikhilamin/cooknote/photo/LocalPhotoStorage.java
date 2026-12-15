package com.nikhilamin.cooknote.photo;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Photo files on the local file system under {@code COOKNOTE_PHOTO_STORAGE_DIR}:
 *
 * <pre>
 * {root}/{ownerId}/{recipeId}/{photoId}-display.webp
 * {root}/{ownerId}/{recipeId}/{photoId}-thumbnail.webp
 * </pre>
 *
 * Every path segment is a server-generated UUID; nothing from a request is ever part of a path.
 * Writes go to a {@code .tmp} file in the same folder and are then moved into place atomically.
 * Removal only touches names that match the layout, so a wrongly configured root cannot lose other
 * files.
 *
 * <p>Used when {@code cooknote.photos.storage} is {@code local} (the default); the write check below
 * therefore runs only then. In production {@link S3PhotoStorage} replaces it.
 */
@Component
@ConditionalOnProperty(name = "cooknote.photos.storage", havingValue = "local", matchIfMissing = true)
class LocalPhotoStorage implements PhotoStorage {

    private static final String UUID_TEXT = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";
    private static final Pattern FOLDER = Pattern.compile(UUID_TEXT);
    private static final Pattern FILE = Pattern.compile("(" + UUID_TEXT + ")-(display|thumbnail)\\.webp(\\.tmp)?");
    private static final String TEMPORARY = ".tmp";

    private final Path root;

    /** Creates the folder if missing and checks it can be written; startup stops if not. */
    LocalPhotoStorage(PhotoStorageProperties properties) {
        this.root = properties.root();
        try {
            Files.createDirectories(root);
            Path probe = Files.createTempFile(root, "write-check-", ".probe");
            Files.delete(probe);
        } catch (IOException | RuntimeException ex) {
            throw new IllegalStateException(
                    PhotoStorageProperties.STORAGE_DIR_SETTING + ": the photo folder " + root
                            + " cannot be created or written to ("
                            + ex.getClass().getSimpleName() + ").",
                    ex);
        }
    }

    /** The absolute storage folder, for startup diagnostics. */
    Path root() {
        return root;
    }

    @Override
    public void write(UUID ownerId, UUID recipeId, UUID photoId, ProcessedPhoto photo) {
        Path folder = recipeFolder(ownerId, recipeId);
        try {
            Files.createDirectories(folder);
            writeAtomically(folder, fileName(photoId, Variant.DISPLAY), photo.display());
            writeAtomically(folder, fileName(photoId, Variant.THUMBNAIL), photo.thumbnail());
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not write photo " + photoId, ex);
        }
    }

    private static void writeAtomically(Path folder, String name, byte[] bytes) throws IOException {
        Path temporary = folder.resolve(name + TEMPORARY);
        Files.write(temporary, bytes);
        Files.move(temporary, folder.resolve(name), StandardCopyOption.ATOMIC_MOVE);
    }

    @Override
    public Optional<byte[]> read(UUID ownerId, UUID recipeId, UUID photoId, Variant variant) {
        try {
            return Optional.of(
                    Files.readAllBytes(recipeFolder(ownerId, recipeId).resolve(fileName(photoId, variant))));
        } catch (NoSuchFileException ex) {
            return Optional.empty();
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not read photo " + photoId, ex);
        }
    }

    @Override
    public void deletePhoto(UUID ownerId, UUID recipeId, UUID photoId) {
        Path folder = recipeFolder(ownerId, recipeId);
        try {
            for (Variant variant : Variant.values()) {
                Files.deleteIfExists(folder.resolve(fileName(photoId, variant)));
                Files.deleteIfExists(folder.resolve(fileName(photoId, variant) + TEMPORARY));
            }
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not delete photo " + photoId, ex);
        }
    }

    @Override
    public void deleteRecipe(UUID ownerId, UUID recipeId) {
        deleteRecipeFolder(recipeFolder(ownerId, recipeId));
    }

    @Override
    public void deleteOwner(UUID ownerId) {
        Path owner = root.resolve(ownerId.toString());
        if (!Files.isDirectory(owner)) {
            return;
        }
        for (Path recipe : list(owner)) {
            if (Files.isDirectory(recipe) && FOLDER.matcher(name(recipe)).matches()) {
                deleteRecipeFolder(recipe);
            }
        }
        deleteIfEmpty(owner);
    }

    private void deleteRecipeFolder(Path folder) {
        if (!Files.isDirectory(folder)) {
            return;
        }
        try {
            for (Path file : list(folder)) {
                if (Files.isRegularFile(file) && FILE.matcher(name(file)).matches()) {
                    Files.deleteIfExists(file);
                }
            }
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not delete photo files in " + folder.getFileName(), ex);
        }
        deleteIfEmpty(folder);
    }

    @Override
    public List<StoredFile> files() {
        List<StoredFile> files = new ArrayList<>();
        if (!Files.isDirectory(root)) {
            return files;
        }
        for (Path owner : layoutFolders(root)) {
            for (Path recipe : layoutFolders(owner)) {
                for (Path file : list(recipe)) {
                    Matcher matcher = FILE.matcher(name(file));
                    if (Files.isRegularFile(file) && matcher.matches()) {
                        files.add(new StoredFile(
                                UUID.fromString(name(owner)),
                                UUID.fromString(name(recipe)),
                                UUID.fromString(matcher.group(1)),
                                Variant.fromPathValue(matcher.group(2)).orElseThrow(),
                                matcher.group(3) != null,
                                modified(file)));
                    }
                }
            }
        }
        return files;
    }

    @Override
    public void delete(StoredFile file) {
        String name = fileName(file.photoId(), file.variant()) + (file.temporary() ? TEMPORARY : "");
        try {
            Files.deleteIfExists(recipeFolder(file.ownerId(), file.recipeId()).resolve(name));
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not delete photo file of " + file.photoId(), ex);
        }
    }

    @Override
    public int deleteEmptyFolders(Instant before) {
        int removed = 0;
        if (!Files.isDirectory(root)) {
            return removed;
        }
        for (Path owner : layoutFolders(root)) {
            for (Path recipe : layoutFolders(owner)) {
                if (isEmpty(recipe) && modified(recipe).isBefore(before) && deleteIfEmpty(recipe)) {
                    removed++;
                }
            }
            if (isEmpty(owner) && modified(owner).isBefore(before) && deleteIfEmpty(owner)) {
                removed++;
            }
        }
        return removed;
    }

    // --- Helpers ----------------------------------------------------------------------------------------

    private Path recipeFolder(UUID ownerId, UUID recipeId) {
        return root.resolve(ownerId.toString()).resolve(recipeId.toString());
    }

    private static String fileName(UUID photoId, Variant variant) {
        return photoId + "-" + variant.pathValue() + ".webp";
    }

    private static String name(Path path) {
        return path.getFileName().toString();
    }

    private static List<Path> layoutFolders(Path parent) {
        return list(parent).stream()
                .filter(Files::isDirectory)
                .filter(folder -> FOLDER.matcher(name(folder)).matches())
                .toList();
    }

    private static List<Path> list(Path folder) {
        try (Stream<Path> entries = Files.list(folder)) {
            return entries.toList();
        } catch (NoSuchFileException ex) {
            return List.of();
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not list " + folder.getFileName(), ex);
        }
    }

    private static boolean isEmpty(Path folder) {
        return list(folder).isEmpty();
    }

    private static Instant modified(Path path) {
        try {
            return Files.getLastModifiedTime(path).toInstant();
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not read the time of " + path.getFileName(), ex);
        }
    }

    /** {@code true} when the folder was removed; a folder with anything left in it stays. */
    private static boolean deleteIfEmpty(Path folder) {
        try {
            return Files.deleteIfExists(folder);
        } catch (DirectoryNotEmptyException ex) {
            return false;
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not delete folder " + folder.getFileName(), ex);
        }
    }
}
