package com.nikhilamin.cooknote.photo;

import com.nikhilamin.cooknote.photo.PhotoRepository.PhotoRow;
import java.sql.Types;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * {@code submission_photo} SQL: the photo of an unfinished entry (010 data-model.md, research R5).
 * Every value is a bound parameter.
 */
@Repository
class SubmissionPhotoRepository {

    private final JdbcClient jdbc;

    SubmissionPhotoRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    void insert(UUID submissionId, UUID photoId, int width, int height, Instant now) {
        jdbc.sql("""
                        INSERT INTO submission_photo (submission_id, id, width, height, created_at)
                        VALUES (:submission, :id, :width, :height, :now)
                        """)
                .param("submission", submissionId)
                .param("id", photoId)
                .param("width", width)
                .param("height", height)
                .param(
                        "now",
                        now.truncatedTo(ChronoUnit.MICROS).atOffset(ZoneOffset.UTC),
                        Types.TIMESTAMP_WITH_TIMEZONE)
                .update();
    }

    Optional<PhotoRow> findBySubmission(UUID submissionId) {
        return jdbc.sql("SELECT id, width, height FROM submission_photo WHERE submission_id = :submission")
                .param("submission", submissionId)
                .query((rs, n) -> new PhotoRow(rs.getObject("id", UUID.class), rs.getInt("width"), rs.getInt("height")))
                .optional();
    }

    void deleteBySubmission(UUID submissionId) {
        jdbc.sql("DELETE FROM submission_photo WHERE submission_id = :submission")
                .param("submission", submissionId)
                .update();
    }

    /** Copies the entry's photo, if it has one, to its new recipe: same ID, size and time. */
    void copyToRecipe(UUID submissionId, UUID recipeId) {
        jdbc.sql("""
                        INSERT INTO recipe_photo (recipe_id, id, width, height, created_at)
                        SELECT :recipe, id, width, height, created_at
                          FROM submission_photo
                         WHERE submission_id = :submission
                        """)
                .param("recipe", recipeId)
                .param("submission", submissionId)
                .update();
    }
}
