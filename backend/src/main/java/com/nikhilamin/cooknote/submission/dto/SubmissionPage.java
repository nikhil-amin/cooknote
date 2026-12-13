package com.nikhilamin.cooknote.submission.dto;

import com.nikhilamin.cooknote.recipe.dto.RecipePhoto;
import com.nikhilamin.cooknote.submission.SubmissionStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A page of the owner's unfinished entries, newest first (010 contracts/submissions-api.md). */
public record SubmissionPage(List<Item> items, int page, int size, boolean hasMore) {

    public record Item(
            UUID id,
            SubmissionStatus status,
            String title,
            @Nullable RecipePhoto photo,
            Instant submittedAt) {
        @Override
        public String toString() {
            return "Item[id=" + id + ", status=" + status + "]";
        }
    }
}
