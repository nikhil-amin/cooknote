package com.nikhilamin.cooknote.photo;

import java.util.UUID;

/**
 * Published inside the transaction that replaces or removes a photo (data-model.md "Events"). Once
 * it commits, {@link PhotoFileCleanup} removes the old photo's files.
 */
record PhotoFilesReleased(UUID ownerId, UUID recipeId, UUID photoId) {}
