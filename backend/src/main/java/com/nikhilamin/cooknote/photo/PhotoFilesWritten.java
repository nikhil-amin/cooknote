package com.nikhilamin.cooknote.photo;

import java.util.UUID;

/**
 * Published inside a photo transaction before its files are written (data-model.md "Events"). If
 * the transaction rolls back, {@link PhotoFileCleanup} removes the new files.
 */
record PhotoFilesWritten(UUID ownerId, UUID recipeId, UUID photoId) {}
