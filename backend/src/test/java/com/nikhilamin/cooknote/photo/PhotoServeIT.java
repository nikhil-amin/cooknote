package com.nikhilamin.cooknote.photo;

import static com.nikhilamin.cooknote.photo.PhotoTestSupport.displayPath;
import static com.nikhilamin.cooknote.photo.PhotoTestSupport.fetch;
import static com.nikhilamin.cooknote.photo.PhotoTestSupport.insertPhoto;
import static com.nikhilamin.cooknote.photo.PhotoTestSupport.servedImage;
import static com.nikhilamin.cooknote.photo.PhotoTestSupport.thumbnailPath;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.insertPublicRecipe;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.insertRecipe;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.newUser;
import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.MutableTestClock;
import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.photo.PhotoTestSupport.Fetched;
import com.nikhilamin.cooknote.recipe.RecipeTestSupport.User;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The core access rule of {@code GET /api/v1/photos/…} (contracts/photos-api.md, FR-013). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({PostgresTestcontainer.class, MutableTestClock.class})
class PhotoServeIT {

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PhotoStorageProperties storage;

    private static void assertNotFound(Fetched fetched) {
        assertThat(fetched.status()).as(fetched.text()).isEqualTo(404);
        JsonNode body = JsonMapper.builder().build().readTree(fetched.text());
        assertThat(body.path("code").asString()).isEqualTo("PHOTO_NOT_FOUND");
        assertThat(body.path("detail").asString()).isEqualTo("This photo could not be found.");
    }

    @Test
    void theOwnerGetsBothVersionsOfAPrivateRecipesPhoto() {
        try (User owner = newUser(port, jdbc, "PhotoOwner")) {
            UUID recipe = insertRecipe(jdbc, owner.id(), "Private dal");
            UUID photo = insertPhoto(jdbc, storage, owner.id(), recipe);

            for (String path : List.of(displayPath(photo), thumbnailPath(photo))) {
                byte[] image = servedImage(fetch(port, path, owner.client()));
                assertThat(ImageHeaders.sniff(image)).contains(ImageHeaders.Format.WEBP);
            }
        }
    }

    @Test
    void everyoneGetsAPublicRecipesPhoto() {
        try (User owner = newUser(port, jdbc, "PhotoOwner");
                User other = newUser(port, jdbc, "PhotoViewer")) {
            UUID recipe = insertPublicRecipe(jdbc, owner.id(), "Public dal", "VEG", Instant.now());
            UUID photo = insertPhoto(jdbc, storage, owner.id(), recipe);

            for (String path : List.of(displayPath(photo), thumbnailPath(photo))) {
                servedImage(fetch(port, path, null));
                servedImage(fetch(port, path, other.client()));
            }
        }
    }

    @Test
    void nobodyElseGetsAPrivateRecipesPhoto() {
        try (User owner = newUser(port, jdbc, "PhotoOwner");
                User other = newUser(port, jdbc, "PhotoSnoop")) {
            UUID recipe = insertRecipe(jdbc, owner.id(), "Private dal");
            UUID photo = insertPhoto(jdbc, storage, owner.id(), recipe);

            for (String path : List.of(displayPath(photo), thumbnailPath(photo))) {
                assertNotFound(fetch(port, path, null));
                assertNotFound(fetch(port, path, other.client()));
            }
        }
    }

    @Test
    void unknownMalformedAndWrongVariantAddressesAreTheSame404() {
        try (User owner = newUser(port, jdbc, "PhotoOwner")) {
            UUID recipe = insertRecipe(jdbc, owner.id(), "Private dal");
            UUID photo = insertPhoto(jdbc, storage, owner.id(), recipe);

            assertNotFound(fetch(port, displayPath(UUID.randomUUID()), owner.client()));
            assertNotFound(fetch(port, "/api/v1/photos/not-a-uuid/display", owner.client()));
            assertNotFound(fetch(port, "/api/v1/photos/" + photo.toString().toUpperCase() + "/display", null));
            assertNotFound(fetch(port, "/api/v1/photos/" + photo + "/original", owner.client()));
        }
    }
}
