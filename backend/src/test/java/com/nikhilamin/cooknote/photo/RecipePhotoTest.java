package com.nikhilamin.cooknote.photo;

import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.recipe.dto.RecipePhoto;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The photo member's addresses (contracts/photos-api.md "RecipePhoto object", research R15). */
class RecipePhotoTest {

    @Test
    void buildsBothAddressesFromThePhotoIdAndCopiesTheSize() {
        UUID id = UUID.fromString("6f1c2b7e-0a4d-4c3e-9f1a-2b3c4d5e6f70");

        RecipePhoto photo = RecipePhoto.of(id, 1600, 1200);

        assertThat(photo.thumbnailUrl()).isEqualTo("/api/v1/photos/6f1c2b7e-0a4d-4c3e-9f1a-2b3c4d5e6f70/thumbnail");
        assertThat(photo.displayUrl()).isEqualTo("/api/v1/photos/6f1c2b7e-0a4d-4c3e-9f1a-2b3c4d5e6f70/display");
        assertThat(photo.width()).isEqualTo(1600);
        assertThat(photo.height()).isEqualTo(1200);
    }
}
